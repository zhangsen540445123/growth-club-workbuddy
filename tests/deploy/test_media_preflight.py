import importlib.util
from pathlib import Path
import tempfile
import types
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location("media_deploy", Path(__file__).resolve().parents[2] / "deploy/deploy.py")
deploy = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(deploy)


class MediaPreflightTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name).resolve()
        for name in ("staging/uploads", "staging/assembly", "blobs", "derived", "nginx-buffer"):
            (self.root / name).mkdir(parents=True, exist_ok=True)
        (self.root / ".volume-id").write_text("unit-system\n")
        self.config = {"services": {
            "growth-club-backend": {"environment": {
                "MEDIA_ROOT": "/media", "MEDIA_ENABLED": "true", "MEDIA_VOLUME_ID": "unit-system",
                "MEDIA_REQUIRE_SEPARATE_FILESYSTEM": "false", "MEDIA_MIN_FREE_BYTES": "0", "MEDIA_MIN_FREE_RATIO": "0"},
                "volumes": [self.mount(self.root, "/media")]},
            "growth-club-admin-web": {"volumes": [self.mount(self.root / "blobs", "/media-blobs", True),
                self.mount(self.root / "nginx-buffer", "/var/cache/nginx/media-body")]}}}

    @staticmethod
    def mount(source, target, readonly=False):
        return {"type": "bind", "source": str(source), "target": target, "read_only": readonly,
                "bind": {"create_host_path": False}}

    def check(self, **kwargs):
        kwargs.setdefault("check_access", lambda *args: True)
        return deploy.check_media(self.config, **kwargs)

    def test_system_filesystem_allowed_without_relaxing_identity(self):
        self.assertFalse(self.check()["requireSeparateFilesystem"])
        self.config["services"]["growth-club-backend"]["environment"]["MEDIA_VOLUME_ID"] = "wrong"
        with self.assertRaisesRegex(deploy.PreflightError, "identity does not match"):
            self.check()

    def test_same_host_filesystem_refused_in_separate_mode(self):
        self.config["services"]["growth-club-backend"]["environment"]["MEDIA_REQUIRE_SEPARATE_FILESYSTEM"] = "true"
        # Explicit device simulation also covers CI systems that place /tmp on tmpfs.
        actual_stat = Path.stat
        with patch.object(Path, "stat", lambda path, *a, **kw: types.SimpleNamespace(st_dev=self.root.stat().st_dev)
                          if path == Path("/") else actual_stat(path, *a, **kw)):
            with self.assertRaisesRegex(deploy.PreflightError, "system disk"):
                self.check()

    def test_separate_host_filesystem_allowed(self):
        self.config["services"]["growth-club-backend"]["environment"]["MEDIA_REQUIRE_SEPARATE_FILESYSTEM"] = "true"
        actual_stat = Path.stat
        with patch.object(Path, "stat", lambda path, *a, **kw: types.SimpleNamespace(st_dev=-1)
                          if path == Path("/") else actual_stat(path, *a, **kw)):
            self.assertTrue(self.check()["requireSeparateFilesystem"])

    def test_missing_directory_or_marker_refused(self):
        (self.root / ".volume-id").unlink()
        with self.assertRaisesRegex(deploy.PreflightError, "identity file"):
            self.check()
        (self.root / ".volume-id").write_text("unit-system")
        (self.root / "derived").rmdir()
        with self.assertRaisesRegex(deploy.PreflightError, "Missing directory"):
            self.check()

    def test_symlink_refused(self):
        (self.root / "derived").rmdir()
        (self.root / "derived").symlink_to(self.root / "blobs", target_is_directory=True)
        with self.assertRaisesRegex(deploy.PreflightError, "symlink"):
            self.check()

    def test_bad_permissions_refused(self):
        with self.assertRaisesRegex(deploy.PreflightError, "UID 1001"):
            self.check(check_access=lambda *args: False)
        calls = iter([True, False])
        with self.assertRaisesRegex(deploy.PreflightError, "UID 101"):
            self.check(check_access=lambda *args: next(calls))

    def test_read_only_and_low_space_refused(self):
        fields = dict(f_flag=1, f_blocks=1000, f_frsize=4096, f_bavail=900)
        with patch.object(deploy.os, "statvfs", return_value=types.SimpleNamespace(**fields)):
            with self.assertRaisesRegex(deploy.PreflightError, "read-only"):
                self.check()
        fields["f_flag"] = 0
        self.config["services"]["growth-club-backend"]["environment"]["MEDIA_MIN_FREE_RATIO"] = "0.95"
        with patch.object(deploy.os, "statvfs", return_value=types.SimpleNamespace(**fields)):
            with self.assertRaisesRegex(deploy.PreflightError, "reserve"):
                self.check()

    def test_unsafe_mount_and_missing_mode_refused(self):
        mount = self.config["services"]["growth-club-admin-web"]["volumes"][0]
        mount["read_only"] = False
        with self.assertRaisesRegex(deploy.PreflightError, "read_only"):
            self.check()
        mount["read_only"] = True
        mount["bind"]["create_host_path"] = True
        with self.assertRaisesRegex(deploy.PreflightError, "create_host_path"):
            self.check()
        mount["bind"]["create_host_path"] = False
        del self.config["services"]["growth-club-backend"]["environment"]["MEDIA_REQUIRE_SEPARATE_FILESYSTEM"]
        with self.assertRaisesRegex(deploy.PreflightError, "true or false"):
            self.check()

    def test_compose_217_omitted_false_retains_mount_protection(self):
        mount = self.config["services"]["growth-club-backend"]["volumes"][0]
        service = {"volumes": [mount]}
        mount["bind"] = {}
        self.assertEqual(self.root, deploy.bind_source(service, "/media"))
        del mount["bind"]
        with self.assertRaisesRegex(deploy.PreflightError, "create_host_path"):
            deploy.bind_source(service, "/media")
        mount["bind"] = {"create_host_path": True}
        with self.assertRaisesRegex(deploy.PreflightError, "create_host_path"):
            deploy.bind_source(service, "/media")

    def test_compose_errors_hide_credentials(self):
        with patch.object(deploy.subprocess, "run", return_value=types.SimpleNamespace(returncode=1, stdout="secret", stderr="password")):
            with self.assertRaises(deploy.PreflightError) as error:
                deploy.load_config(["docker", "compose"], self.root)
            self.assertNotIn("secret", str(error.exception).replace("secrets", ""))
            self.assertNotIn("password", str(error.exception))

    def test_failed_preflight_never_pulls_or_starts(self):
        args = types.SimpleNamespace(project_directory=str(self.root), env_file=".env", file=None, action="up")
        with patch.object(deploy, "check_docker_host"), patch.object(deploy, 'check_upload_storage'), patch.object(deploy, "load_config", return_value=self.config), patch.object(deploy, "check_media", side_effect=deploy.PreflightError("failed")), patch.object(deploy.subprocess, "run") as process:
            with self.assertRaises(deploy.PreflightError):
                deploy.run(args)
            process.assert_not_called()

    def test_up_rechecks_before_starting_and_only_pulls_app_images(self):
        args = types.SimpleNamespace(project_directory=str(self.root), env_file=".env", file=None, action="up")
        with patch.object(deploy, "check_docker_host"), patch.object(deploy, 'check_upload_storage'), patch.object(deploy, "load_config", return_value=self.config), patch.object(deploy, "check_media", return_value={}) as check, patch.object(deploy.subprocess, "run") as process:
            deploy.run(args)
            self.assertEqual(2, check.call_count)
            self.assertEqual(["pull", "growth-club-backend", "growth-club-admin-web"], process.call_args_list[0].args[0][-3:])
            self.assertEqual(["up", "-d", "--wait", "--wait-timeout", "600"], process.call_args_list[1].args[0][-5:])

    def test_legacy_bind_must_match_volume_and_stay_readonly(self):
        self.config['volumes'] = {'uploads': {'name': 'isolated-uploads'}}
        self.config['services']['growth-club-backend']['volumes'].append({'type': 'volume', 'source': 'uploads', 'target': '/upload'})
        mount = self.mount(self.root / 'blobs', '/legacy-blobs', True)
        self.config['services']['growth-club-admin-web']['volumes'].append(mount)
        with patch.object(deploy, 'identity_access', return_value=True):
            self.assertEqual(str(self.root / 'blobs'), deploy.check_upload_storage(self.config, inspect=lambda name: self.root))
            mount['source'] = str(self.root)
            with self.assertRaisesRegex(deploy.PreflightError, 'Mountpoint/blobs'):
                deploy.check_upload_storage(self.config, inspect=lambda name: self.root)
            mount['source'] = str(self.root / 'blobs')
            mount['read_only'] = False
            with self.assertRaisesRegex(deploy.PreflightError, 'read_only'):
                deploy.check_upload_storage(self.config, inspect=lambda name: self.root)

    def test_remote_docker_endpoint_refused(self):
        with patch.object(deploy.platform, "system", return_value="Linux"), patch.object(Path, "exists", return_value=False), patch.dict(deploy.os.environ, {"DOCKER_HOST": "ssh://other-host", "DOCKER_CONTEXT": ""}):
            with self.assertRaisesRegex(deploy.PreflightError, "local Unix"):
                deploy.check_docker_host()

    def test_initial_upload_volume_creates_only_blobs_and_preserves_existing_files(self):
        volume = self.root / 'named-volume'
        volume.mkdir()
        self.config['volumes'] = {'uploads': {'name': 'isolated-uploads'}}
        self.config['services']['growth-club-backend']['volumes'].append({'type': 'volume', 'source': 'uploads', 'target': '/upload'})
        with patch.object(deploy.subprocess, 'run'), patch.object(deploy, 'inspect_upload_volume', return_value=volume), patch.object(deploy.os, 'chown') as chown, patch.object(deploy.os, 'chmod') as chmod:
            deploy.init_upload_volume(self.config, True)
            self.assertTrue((volume / 'blobs').is_dir())
            self.assertEqual(2, chown.call_count)
            self.assertEqual(1, chmod.call_count)
            existing = volume / 'blobs/existing-file'
            existing.write_text('preserved')
            chown.reset_mock()
            chmod.reset_mock()
            deploy.init_upload_volume(self.config, True)
            self.assertEqual('preserved', existing.read_text())
            chown.assert_not_called()
            chmod.assert_not_called()

    def test_upload_initialization_requires_explicit_apply(self):
        self.config['volumes'] = {'uploads': {'name': 'isolated-uploads'}}
        self.config['services']['growth-club-backend']['volumes'].append({'type': 'volume', 'source': 'uploads', 'target': '/upload'})
        with patch.object(deploy.subprocess, 'run') as process:
            with self.assertRaisesRegex(deploy.PreflightError, 'pass --apply'):
                deploy.init_upload_volume(self.config, False)
            process.assert_not_called()

    def test_mount_access_does_not_require_docker_host_parent_access(self):
        if deploy.os.geteuid() != 0:
            self.skipTest('Container UID permission check needs root')
        host_parent = self.root / 'docker-private-parent'
        mounted = host_parent / 'volume'
        mounted.mkdir(parents=True)
        host_parent.chmod(0o700)
        mounted.chmod(0o755)
        deploy.os.chown(mounted, 1001, 1001)
        self.assertTrue(deploy.identity_access(1001, 1001, [(mounted, deploy.os.R_OK | deploy.os.W_OK | deploy.os.X_OK)]))
        mounted.chmod(0o500)
        self.assertFalse(deploy.identity_access(1001, 1001, [(mounted, deploy.os.W_OK | deploy.os.X_OK)]))


if __name__ == "__main__":
    unittest.main()

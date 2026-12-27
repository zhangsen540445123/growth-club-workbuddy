#!/usr/bin/env python3
"""Linux host preflight and Compose startup; never source .env as shell code."""
import argparse
import json
import math
import os
from pathlib import Path
import platform
import subprocess
import sys


class PreflightError(Exception):
    pass


def boolean(value, name):
    text = str(value).lower()
    if text not in ("true", "false"):
        raise PreflightError(name + " must be true or false")
    return text == "true"


def bind_source(service, target, read_only=False):
    mounts = [v for v in service.get("volumes", []) if v.get("target") == target]
    if len(mounts) != 1 or mounts[0].get("type") != "bind":
        raise PreflightError(target + " must have exactly one host bind mount")
    mount = mounts[0]
    if mount.get("bind", {}).get("create_host_path") is not False:
        raise PreflightError(target + " must disable create_host_path")
    if bool(mount.get("read_only", False)) != read_only:
        raise PreflightError(target + " has an unexpected read_only setting")
    path = Path(mount["source"])
    if not path.is_absolute() or path == Path("/"):
        raise PreflightError(target + " requires an absolute non-root directory")
    return path


def require_directory(path):
    if path.is_symlink() or path.resolve() != path or not path.is_dir():
        raise PreflightError("Missing directory or symlink in media path: " + str(path))


def identity_access(uid, gid, directories, readable_files=()):
    """Check real effective access without creating a probe file on the volume."""
    def accessible():
        return all(os.access(p, mode, effective_ids=True) for p, mode in directories) and all(
            os.access(p, os.R_OK, effective_ids=True) for p in readable_files)

    if os.geteuid() == uid:
        return accessible()
    if os.geteuid() != 0:
        raise PreflightError("Run the host preflight with sudo to verify container UID permissions")
    pid = os.fork()
    if pid == 0:
        try:
            os.setgroups([])
            os.setgid(gid)
            os.setuid(uid)
            os._exit(0 if accessible() else 1)
        except BaseException:
            os._exit(1)
    _, status = os.waitpid(pid, 0)
    return os.WIFEXITED(status) and os.WEXITSTATUS(status) == 0


def check_media(config, check_access=identity_access):
    if platform.system() != "Linux":
        raise PreflightError("Run this check on the Linux Docker host, not a Windows or remote Docker client")
    services = config.get("services", {})
    backend = services.get("growth-club-backend", {})
    web = services.get("growth-club-admin-web", {})
    env = backend.get("environment", {})
    if not isinstance(env, dict) or env.get("MEDIA_ROOT") != "/media":
        raise PreflightError("Backend MEDIA_ROOT must remain /media")
    separate = boolean(env.get("MEDIA_REQUIRE_SEPARATE_FILESYSTEM"), "MEDIA_REQUIRE_SEPARATE_FILESYSTEM")
    enabled = boolean(env.get("MEDIA_ENABLED"), "MEDIA_ENABLED")
    root = bind_source(backend, "/media")
    if bind_source(web, "/media-blobs", True) != root / "blobs":
        raise PreflightError("Nginx must read only the configured media/blobs directory")
    if bind_source(web, "/var/cache/nginx/media-body") != root / "nginx-buffer":
        raise PreflightError("Nginx request buffering must stay in media/nginx-buffer")
    for service in (backend, web):
        if any(v.get("type") == "tmpfs" or "propagation" in v.get("bind", {}) for v in service.get("volumes", [])):
            raise PreflightError("Custom tmpfs/propagation mounts require a separate storage review")
    require_directory(root)
    directories = [root / name for name in ("staging", "staging/uploads", "staging/assembly", "blobs", "derived", "nginx-buffer")]
    for path in directories:
        require_directory(path)
        if path.stat().st_dev != root.stat().st_dev:
            raise PreflightError("Media directories must stay on the same filesystem: " + str(path))
    if separate and root.stat().st_dev == Path("/").stat().st_dev:
        raise PreflightError("Separate filesystem required: media currently resolves to the host system disk")
    marker = root / ".volume-id"
    expected = str(env.get("MEDIA_VOLUME_ID", "")).strip()
    if not expected or len(expected.encode("utf-8")) > 256:
        raise PreflightError("MEDIA_VOLUME_ID must contain a non-empty directory identifier (max 256 bytes)")
    if marker.is_symlink() or not marker.is_file():
        raise PreflightError("Media directory identity file .volume-id is missing or is a symlink")
    with marker.open("rb") as stream:
        actual = stream.read(257).decode("utf-8").strip()
    if actual != expected:
        raise PreflightError("Media directory identity does not match MEDIA_VOLUME_ID")
    for service, uid in ((backend, "1001"), (web, "101")):
        if str(service.get("user", "")) not in ("", uid, uid + ":" + uid):
            raise PreflightError("Custom container user is not supported by this permission check")
    backend_dirs = [(p, os.R_OK | os.W_OK | os.X_OK) for p in [root] + directories[:-1]]
    if not check_access(1001, 1001, backend_dirs, [marker]):
        raise PreflightError("Backend UID 1001 cannot read/write the media directory or read its identity")
    if not check_access(101, 101, [(root, os.X_OK), (root / "blobs", os.R_OK | os.X_OK), (root / "nginx-buffer", os.R_OK | os.W_OK | os.X_OK)]):
        raise PreflightError("Nginx UID 101 cannot read blobs or write request buffers")
    space = os.statvfs(root)
    if space.f_flag & getattr(os, "ST_RDONLY", 1):
        raise PreflightError("Media filesystem is read-only")
    try:
        minimum = int(env.get("MEDIA_MIN_FREE_BYTES", ""))
        ratio = float(env.get("MEDIA_MIN_FREE_RATIO", ""))
        if minimum < 0 or not math.isfinite(ratio) or not 0 <= ratio < 1:
            raise ValueError()
    except (TypeError, ValueError):
        raise PreflightError("Invalid media free-space limits") from None
    total = space.f_blocks * space.f_frsize
    free = space.f_bavail * space.f_frsize
    reserve = max(minimum, math.ceil(total * ratio))
    if free <= reserve:
        raise PreflightError("Media free space is below the configured reserve; deployment stopped")
    return {"directory": str(root), "mediaEnabled": enabled, "requireSeparateFilesystem": separate,
            "totalBytes": total, "availableBytes": free, "minimumReserveBytes": reserve}


def load_config(command, directory):
    # Capture output: the resolved document contains secrets and must never be logged.
    result = subprocess.run(command + ["config", "--format", "json"], cwd=directory,
                            text=True, capture_output=True)
    if result.returncode:
        raise PreflightError("Compose configuration rejected; check Docker/Compose compatibility and .env (resolved secrets are not printed)")
    try:
        return json.loads(result.stdout)
    except ValueError:
        raise PreflightError("Compose did not return a valid JSON configuration") from None


def check_docker_host():
    if platform.system() != "Linux" or Path("/.dockerenv").exists():
        raise PreflightError("Run this entrypoint directly on the Linux Docker host")
    endpoint = os.environ.get("DOCKER_HOST", "")
    if not endpoint or os.environ.get("DOCKER_CONTEXT"):
        result = subprocess.run(["docker", "context", "inspect"], text=True, capture_output=True)
        try:
            endpoint = json.loads(result.stdout)[0]["Endpoints"]["docker"]["Host"]
        except (ValueError, KeyError, IndexError):
            raise PreflightError("Cannot determine the local Docker endpoint") from None
    if not endpoint.startswith("unix://"):
        raise PreflightError("A local Unix Docker socket is required for host filesystem checks")
    result = subprocess.run(["docker", "info", "--format", "{{json .SecurityOptions}}"], text=True, capture_output=True)
    if result.returncode:
        raise PreflightError("Cannot access the Docker daemon")
    if "rootless" in result.stdout or "userns" in result.stdout:
        raise PreflightError("Rootless/user-namespace Docker requires an explicit UID mapping review")


def run(args):
    check_docker_host()
    directory = Path(args.project_directory).resolve()
    command = ["docker", "compose", "--project-directory", str(directory)]
    for path in args.file or ["docker-compose.yml"]:
        command += ["-f", str((directory / path).resolve())]
    command += ["--env-file", str((directory / args.env_file).resolve())]
    result = check_media(load_config(command, directory))
    print(json.dumps({"mediaPreflight": "passed", **result}), flush=True)
    if args.action == "up":
        # Pull only application images: do not upgrade the production database image implicitly.
        subprocess.run(command + ["pull", "growth-club-backend", "growth-club-admin-web"], cwd=directory, check=True)
        check_media(load_config(command, directory))
        subprocess.run(command + ["up", "-d", "--wait", "--wait-timeout", "600"], cwd=directory, check=True)
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("check", "up"))
    parser.add_argument("--project-directory", default=str(Path(__file__).resolve().parents[1]))
    parser.add_argument("--env-file", default=".env")
    parser.add_argument("-f", "--file", action="append", help="Compose files, in merge order; default docker-compose.yml")
    args = parser.parse_args()
    try:
        return run(args)
    except (PreflightError, OSError, UnicodeError, subprocess.CalledProcessError) as exc:
        # Never include a resolved Compose document, credentials, or marker contents.
        print("Deployment stopped: " + str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())

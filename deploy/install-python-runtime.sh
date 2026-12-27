#!/bin/sh
# Install the verified standalone runtime without changing CentOS system Python.
set -eu
umask 022
archive=${1:?Usage: install-python-runtime.sh /path/to/cpython-archive.tar.gz}
[ "$(id -u)" = 0 ] || { echo 'Run as root to install under /opt/gcw-runtime' >&2; exit 1; }
expected=ef9f5f57239a37e2b2cb0d8b46224e0d42726a6cf052eb66031674138bc35388
actual=$(sha256sum -- "$archive" | cut -d' ' -f1)
[ "$actual" = "$expected" ] || { echo 'Runtime archive checksum mismatch' >&2; exit 1; }
root=${GCW_RUNTIME_ROOT:-/opt/gcw-runtime}
case "$root" in /*) ;; *) echo 'Runtime directory must be absolute' >&2; exit 1;; esac
[ "$root" != / ] && [ ! -L "$root" ] || { echo 'Invalid runtime directory' >&2; exit 1; }
target=$root/python-3.11.18-20261215
mkdir -p "$root"
[ ! -L "$target" ] || { echo 'Runtime target must not be a symlink' >&2; exit 1; }
if [ ! -e "$target" ]; then
  temporary=$(mktemp -d "$root/.install.XXXXXXXX")
  trap 'rm -rf -- "$temporary"' EXIT HUP INT TERM
  tar -xzf "$archive" -C "$temporary"
  "$temporary/python/bin/python3" -I -c 'import ssl, sys; assert sys.version_info[:3] == (3, 11, 18); print(sys.version.split()[0], ssl.OPENSSL_VERSION)'
  mv -- "$temporary/python" "$target"
fi
"$target/bin/python3" -I -c 'import ssl, sys; assert sys.version_info[:3] == (3, 11, 18)'
link=$root/.python3.$$
ln -s "$target/bin/python3" "$link"
mv -Tf -- "$link" "$root/python3"
echo "Installed $root/python3; system Python is unchanged"

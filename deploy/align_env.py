#!/usr/bin/env python3
"""Align .env with its template without interpreting or printing values."""
import argparse
import os
from pathlib import Path
import re
import sys
import tempfile


class AlignmentError(ValueError):
    pass


def assignments(text):
    result = {}
    for number, line in enumerate(text.splitlines(), 1):
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        match = re.fullmatch(r'([A-Za-z_][A-Za-z0-9_]*)=(.*)', line)
        if not match:
            raise AlignmentError('Unsupported assignment at line ' + str(number))
        key, value = match.groups()
        if key in result:
            raise AlignmentError('Duplicate variable: ' + key)
        result[key] = (number, value)
    return result


def render(template, current):
    expected, previous = assignments(template), assignments(current)
    unknown = sorted(previous.keys() - expected.keys())
    if unknown:
        raise AlignmentError('Add these existing variables to the template first: ' + ', '.join(unknown))
    lines = template.splitlines()
    for key, (line, default) in expected.items():
        lines[line - 1] = key + '=' + previous.get(key, (line, default))[1]
    return '\n'.join(lines) + '\n', sorted(expected.keys() - previous.keys())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    root = Path(__file__).resolve().parents[1]
    parser.add_argument('--template', type=Path, default=root / '.env.example')
    parser.add_argument('--env', type=Path, default=root / '.env')
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--backup', type=Path, help='Required for writes; a new, non-existing file')
    args = parser.parse_args()
    temporary = None
    try:
        if args.env.is_symlink():
            raise AlignmentError('Refusing to replace a symlink')
        original = args.env.read_bytes()
        result, added = render(args.template.read_text(encoding='utf-8-sig'), original.decode('utf-8-sig'))
        if result.encode('utf-8') == original:
            print('Already aligned; values unchanged.')
            return 0
        print('Alignment required; new variables: ' + (', '.join(added) or 'none'))
        if not args.apply:
            return 1
        if not args.backup:
            raise AlignmentError('--apply requires --backup')
        with args.backup.open('xb') as backup:
            os.chmod(args.backup, 0o600)
            backup.write(original)
        with tempfile.NamedTemporaryFile(dir=args.env.parent, prefix='.env-align-', delete=False) as output:
            temporary = Path(output.name)
            os.chmod(temporary, 0o600)
            output.write(result.encode('utf-8'))
            output.flush()
            os.fsync(output.fileno())
        os.replace(temporary, args.env)
        temporary = None
        print('Aligned every variable to the template line; existing values preserved.')
        return 0
    except (OSError, UnicodeError, AlignmentError) as exc:
        print('Alignment stopped: ' + str(exc), file=sys.stderr)
        return 2
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


if __name__ == '__main__':
    sys.exit(main())

"""Copies the yt-dlp archive and adds compiled code next to its sources, so Python starts it much faster.

Usage: precompile.py SOURCE TARGET
The sources stay: Python falls back to them if it is updated and can't use the compiled code.
"""

import importlib._bootstrap_external
import importlib.util
import os
import sys
import zipfile


def compiled(source, name):
    code = compile(source, name, 'exec', dont_inherit=True, optimize=0)
    return importlib._bootstrap_external._code_to_hash_pyc(code, importlib.util.source_hash(source), False)


def main(source_path, target_path):
    with zipfile.ZipFile(source_path) as source, open(target_path, 'wb') as file:
        with zipfile.ZipFile(file, 'w', zipfile.ZIP_DEFLATED) as target:
            for entry in source.infolist():
                if entry.is_dir() or entry.filename.endswith('.pyc'):
                    continue
                data = source.read(entry)
                target.writestr(entry, data, zipfile.ZIP_DEFLATED)
                if entry.filename.endswith('.py'):
                    target.writestr(
                        zipfile.ZipInfo(entry.filename + 'c', entry.date_time),
                        compiled(data, entry.filename), zipfile.ZIP_DEFLATED)
        file.flush()
        os.fsync(file.fileno())


main(*sys.argv[1:])

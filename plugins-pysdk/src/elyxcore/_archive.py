# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md at the root of the repository.

import stat
from pathlib import Path
from zipfile import BadZipFile, ZipFile, ZIP_DEFLATED, ZIP_STORED

MAX_BYTES = 256 * 1024 * 1024
MAX_WHEEL_BYTES = 64 * 1024 * 1024
MAX_ENTRIES = 2000


def _parts(name: str):
    parts = name.split('/')
    if ('\\' in name or '\0' in name or ':' in name or len(parts) > 64
            or any(part in ('', '.', '..') for part in parts)):
        raise ValueError('Invalid plugin path')
    return parts


def plugin_path(root, name: str) -> Path:
    path = Path(root)
    if path.is_symlink() or not path.is_dir():
        raise ValueError('Invalid plugin directory')
    for part in _parts(name):
        path /= part
        if path.is_symlink():
            raise ValueError('Symbolic link in plugin path')
    return path


def validate_archive(archive: ZipFile, max_bytes=MAX_BYTES, max_entries=MAX_ENTRIES):
    entries = archive.infolist()
    if len(entries) > max_entries:
        raise BadZipFile('Too many plugin files')
    names = set()
    total = 0
    for entry in entries:
        name = entry.filename.removesuffix('/')
        _parts(name)
        if (name in names or entry.orig_filename != entry.filename or stat.S_ISLNK(entry.external_attr >> 16)
                or entry.compress_type not in (ZIP_STORED, ZIP_DEFLATED)):
            raise BadZipFile('Invalid plugin archive entry')
        names.add(name)
        total += entry.file_size
        if total > max_bytes or entry.file_size > 100 * entry.compress_size:
            raise BadZipFile('Plugin archive exceeds extraction limits')
    return total, len(entries)


def extract_archive(archive: ZipFile, root, max_bytes=MAX_BYTES, max_entries=MAX_ENTRIES):
    total, count = validate_archive(archive, max_bytes, max_entries)
    remaining = total
    for entry in archive.infolist():
        path = plugin_path(root, entry.filename.removesuffix('/'))
        if entry.is_dir():
            path.mkdir(parents=True, exist_ok=True)
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        with archive.open(entry) as source, path.open('xb') as target:
            while chunk := source.read(65536):
                remaining -= len(chunk)
                if remaining < 0:
                    raise BadZipFile('Plugin archive exceeds extraction limits')
                target.write(chunk)
    if remaining:
        raise BadZipFile('Incomplete plugin archive')
    return total, count

from __future__ import print_function

import argparse
import hashlib
import io
import json
import os
import posixpath
import sys
import tarfile

try:
    text_type = unicode
except NameError:
    text_type = str


def ensure_text(value):
    if isinstance(value, text_type):
        return value
    return value.decode("utf-8")


def command_output(value, python2=None):
    if python2 is None:
        python2 = sys.version_info[0] == 2
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, text_type):
        return value.encode("utf-8") if python2 else value
    return str(value)


def write_json(path, value):
    parent = os.path.dirname(os.path.abspath(path))
    if parent and not os.path.isdir(parent):
        os.makedirs(parent)
    temp = path + ".tmp"
    with io.open(temp, "w", encoding="utf-8", newline="\n") as stream:
        serialized = json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True)
        stream.write(ensure_text(serialized))
        stream.write(u"\n")
    replace = getattr(os, "replace", None)
    if replace is not None:
        replace(temp, path)
    else:
        if os.path.exists(path):
            os.remove(path)
        os.rename(temp, path)


def get_field(path, dotted):
    with io.open(path, "r", encoding="utf-8-sig") as stream:
        value = json.load(stream)
    for part in dotted.split("."):
        value = value[part]
    return command_output(value)


def validate_archive(path):
    seen = set()
    with tarfile.open(path, "r:gz") as archive:
        for member in archive.getmembers():
            name = member.name.replace("\\", "/")
            normalized = posixpath.normpath(name)
            first_part = normalized.split("/", 1)[0]
            if (
                not name
                or name.startswith("/")
                or normalized in ("", ".", "..")
                or normalized.startswith("../")
                or ":" in first_part
            ):
                raise ValueError("unsafe archive member: " + name)
            if member.issym() or member.islnk():
                raise ValueError("archive links are not allowed: " + name)
            if not member.isfile() and not member.isdir():
                raise ValueError("unsupported archive member type: " + name)
            if normalized in seen:
                raise ValueError("duplicate archive member: " + name)
            seen.add(normalized)


def _file_sha256(path):
    digest = hashlib.sha256()
    with io.open(path, "rb") as stream:
        while True:
            chunk = stream.read(1024 * 1024)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def dependency_fingerprint(lib_dir):
    rows = []
    for name in sorted(os.listdir(lib_dir)):
        full_path = os.path.join(lib_dir, name)
        if not os.path.isfile(full_path) or not name.endswith(".jar") or name.startswith("ruoyi-"):
            continue
        rows.append("%s  %s\n" % (_file_sha256(full_path), name))
    return hashlib.sha256("".join(rows).encode("utf-8")).hexdigest()


def write_state(path, version, fingerprint, schema_hash, init_hash, installed_at):
    write_json(
        path,
        {
            "formatVersion": 1,
            "patchVersion": version,
            "dependencyFingerprint": fingerprint,
            "installedAt": installed_at,
            "database": {
                "schemaSha256": schema_hash,
                "initDataSha256": init_hash,
            },
        },
    )


def main():
    parser = argparse.ArgumentParser(description="CRM incremental patch manifest utility")
    sub = parser.add_subparsers(dest="command")

    get_parser = sub.add_parser("get")
    get_parser.add_argument("path")
    get_parser.add_argument("field")

    archive_parser = sub.add_parser("validate-archive")
    archive_parser.add_argument("path")

    fingerprint_parser = sub.add_parser("fingerprint")
    fingerprint_parser.add_argument("lib_dir")

    state_parser = sub.add_parser("write-state")
    for argument in ("path", "version", "fingerprint", "schema_hash", "init_hash", "installed_at"):
        state_parser.add_argument(argument)

    args = parser.parse_args()
    if args.command == "get":
        print(get_field(args.path, args.field))
    elif args.command == "validate-archive":
        validate_archive(args.path)
    elif args.command == "fingerprint":
        print(dependency_fingerprint(args.lib_dir))
    elif args.command == "write-state":
        write_state(
            args.path,
            args.version,
            args.fingerprint,
            args.schema_hash,
            args.init_hash,
            args.installed_at,
        )
    else:
        parser.error("command is required")


if __name__ == "__main__":
    main()

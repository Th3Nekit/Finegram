# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

import json
import os
import re

REFMAPS = ("refmap.json", "refmap.yml", "refmap.yaml")

_DEFAULT_MAIN = "main.py"
_DEFAULT_METAS = ("metainfo.json", "metainfo.yml", "metainfo.yaml", "meta.yml", "meta.yaml")
_STRING_FILES = ("strings.json", "strings.yml", "strings.yaml")
_REFMAP_KEYS = ("main", "entry", "metainfo", "assets", "strings")
_METAINFO_DEFAULTS = {"description": "Description not provided", "version": "1.0.0", "icon": "",
                      "author": "Unknown author", "min_version": "", "app_version": "", "sdk_version": "",
                      "requires": {}}
_MAX_METADATA_BYTES = 2 * 1024 * 1024
_PLACEHOLDER = re.compile(r"\{([A-Za-z0-9_.-]{1,64})\}")

def is_bundle(path):

    if not os.path.isdir(path):
        return False
    return any(os.path.isfile(os.path.join(path, name)) for name in REFMAPS) or _find_default(path) is not None

def _find_default(root):

    direct = os.path.join(root, _DEFAULT_MAIN)
    if os.path.isfile(direct):
        return direct
    try:
        names = sorted(os.listdir(root))
    except OSError:
        return None
    for name in names:
        nested = os.path.join(root, name, _DEFAULT_MAIN)
        if os.path.isfile(nested):
            return nested
        deeper = os.path.join(root, name, "src", _DEFAULT_MAIN)
        if os.path.isfile(deeper):
            return deeper
    return None

def read_refmap(root):
    for name in REFMAPS:
        path = _resolve(root, name)
        if path and os.path.isfile(path):
            return _read_object(path, _REFMAP_KEYS)
    return {}


def _flat_yaml(text):
    data = {}
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or ":" not in line:
            continue
        key, value = line.split(":", 1)
        value = value.split(" #", 1)[0].strip().strip('\"\'')
        if key.strip() and value:
            data.setdefault(key.strip(), value)
    return data


def _is_yaml(name):
    return name.lower().endswith((".yml", ".yaml"))


def _load_yaml(text, plain):
    import yaml

    names = ("CBaseLoader", "BaseLoader") if plain else ("CSafeLoader", "SafeLoader")
    loader = next(getattr(yaml, name) for name in names if hasattr(yaml, name))
    return yaml.load(text, Loader=loader)


def parse_data(text, name):
    if name.lower().endswith(".json"):
        return json.loads(text)
    if _is_yaml(name):
        return _load_yaml(text, False)
    return {}


def parse_object(text, name, expected=()):
    if not _is_yaml(name):
        data = json.loads(text)
        return data if isinstance(data, dict) else {}
    try:
        data = _load_yaml(text, True)
    except Exception:
        data = None
    if not isinstance(data, dict) or expected and not any(key in data for key in expected):
        return _flat_yaml(text)
    return {str(key): value for key, value in data.items()}


def _read_text(path):
    with open(path, "rb") as handle:
        raw = handle.read(_MAX_METADATA_BYTES + 1)
    if len(raw) > _MAX_METADATA_BYTES:
        raise ValueError("metadata size")
    return raw.decode("utf-8-sig")


def _read_object(path, expected=()):
    try:
        return parse_object(_read_text(path), path, expected)
    except (OSError, ValueError, RecursionError):
        return {}

def _resolve(root, value):

    if not isinstance(value, str) or not value:
        return None
    root = os.path.realpath(root)
    full = os.path.realpath(os.path.join(root, value))
    try:
        if os.path.commonpath((root, full)) != root:
            return None
    except ValueError:
        return None
    return full if os.path.exists(full) else None

def main_path(root):

    refmap = read_refmap(root)
    return _resolve(root, refmap.get("main")) or _resolve(root, refmap.get("entry")) or _find_default(root)

def assets_dir(root):
    refmap = read_refmap(root)
    found = _resolve(root, refmap.get("assets"))
    if found:
        return found
    main = main_path(root)
    if not main:
        return None

    for parent in (os.path.dirname(os.path.dirname(main)), os.path.dirname(main), root):
        for name in ("res", "assets"):
            guess = _resolve(root, os.path.relpath(os.path.join(parent, name), root))
            if guess and os.path.isdir(guess):
                return guess
    return None

def strings_dir(root):
    refmap = read_refmap(root)
    found = _resolve(root, refmap.get("strings"))
    if found:
        return found
    main = main_path(root)
    if not main:
        return None
    for parent in (os.path.dirname(os.path.dirname(main)), os.path.dirname(main), root):
        for name in ("locales", "strings"):
            guess = _resolve(root, os.path.relpath(os.path.join(parent, name), root))
            if guess and os.path.isdir(guess):
                return guess
    return None

def _metainfo_path(root):
    meta_name = read_refmap(root).get("metainfo")
    path = _resolve(root, meta_name)
    if path is not None or meta_name:
        return path
    parents = [root]
    main = main_path(root)
    if main:
        parents.extend((os.path.dirname(main), os.path.dirname(os.path.dirname(main))))
    for name in _DEFAULT_METAS:
        for parent in parents:
            guess = _resolve(root, os.path.relpath(os.path.join(parent, name), root))
            if guess and os.path.isfile(guess):
                return guess
    return None

def read_metainfo(root):
    path = _metainfo_path(root)
    data = _read_object(path, ("id",)) if path else {}
    return {**_METAINFO_DEFAULTS, **data}

def read_metadata(root):

    path = _metainfo_path(root)
    meta = {}
    if path:
        data = _read_object(path, ("id",))
        meta = {key: str(value) for key, value in data.items()
                if isinstance(value, (str, int, float))}
    if not re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}", meta.get("id", "")):
        return {}
    if any(key != "id" and _PLACEHOLDER.search(value) for key, value in meta.items()):
        table = _strings(root)
        if table:
            for key, value in list(meta.items()):
                if key != "id":
                    meta[key] = _PLACEHOLDER.sub(lambda match: table.get(match.group(1), match.group(0)), value)
    if not meta.get("name"):
        meta["name"] = meta["id"]
    return meta

def _language():
    try:
        from org.telegram.messenger import LocaleController
        return str(LocaleController.getInstance().getCurrentLocale().getLanguage())
    except Exception:
        return "en"

def read_strings(root, plain=False):
    found = strings_dir(root)
    if not found:
        found = next((path for path in (_resolve(root, name) for name in _STRING_FILES) if path), None)
    if not found:
        return {}
    if os.path.isfile(found):
        data = _read_strings_file(found, plain)
        return {"en": {str(key).replace("__", ""): value for key, value in data.items()}} if data else {}
    tables = {}
    try:
        names = sorted(os.listdir(found))
    except OSError:
        return {}
    for name in names:
        path = _resolve(found, name)
        if not path or not os.path.isfile(path) or _resolve(root, os.path.relpath(path, root)) is None:
            continue
        if not name.lower().endswith((".json", ".yml", ".yaml")):
            continue
        parts = name.split(".")[0].split("_")
        data = _read_strings_file(path, plain)
        if data:
            tables.setdefault(parts[-1] if len(parts) > 1 else "en", {}).update(data)
    return tables

def _read_strings_file(path, plain):
    if plain:
        return _read_object(path)
    try:
        data = parse_data(_read_text(path), path)
    except Exception:
        return _read_object(path)
    return data if isinstance(data, dict) else {}

def _strings(root):
    tables = read_strings(root, True)
    table = {}
    for language in ("en", _language()):
        table.update({key: value for key, value in tables.get(language, {}).items() if isinstance(value, str)})
    return table

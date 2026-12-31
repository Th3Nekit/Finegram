# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

import ast
import builtins
import collections
import contextvars
import importlib.machinery
import importlib.util
import json
import marshal
import os
import re
import sys
import time
import tokenize
import unicodedata
import threading
import traceback
import types
from finegram import security

_META_PATTERN = re.compile(
    r"^__(?P<key>[a-z_]+)__\s*=\s*(?P<quote>['\"])(?P<value>.*?)(?P=quote)",
    re.MULTILINE,
)

_META_KEYS = ("id", "name", "version", "author", "description", "min_version", "icon",
              "app_version", "sdk_version")

_loaded = {}
_activations = {}
_callback_owner = contextvars.ContextVar("finegram_callback_owner", default=None)
_notification_subs = {}
_notification_lock = threading.RLock()

_settings = {}

_errors = {}

_settings_path = None
_log_sink = None
_security_blocked = {}

_recent = collections.deque(maxlen=400)

def configure(settings_path, log_sink=None, libs_path=None, libs_progress=None):

    global _settings_path, _log_sink, _settings
    _settings_path = settings_path
    _log_sink = log_sink
    security.configure(os.path.join(os.path.dirname(settings_path), "plugin-security.json"))
    with _settings_lock:
        _settings = _read_settings()
    if libs_path:
        from finegram import libs
        libs.configure(libs_path, libs_progress)
    _install_sensor_guard()


_sensor_guard_installed = False
_sensor_handler = None
_sensor_handler_lock = threading.Lock()


def _get_sensor_handler():
    global _sensor_handler
    if _sensor_handler is not None:
        return _sensor_handler
    with _sensor_handler_lock:
        if _sensor_handler is not None:
            return _sensor_handler
        from java import jclass
        HandlerThread = jclass("android.os.HandlerThread")
        Handler = jclass("android.os.Handler")
        thread = HandlerThread("fg-plugin-sensors")
        thread.setDaemon(True)
        thread.start()
        _sensor_handler = Handler(thread.getLooper())
        return _sensor_handler


def _install_sensor_guard():
    global _sensor_guard_installed
    if _sensor_guard_installed:
        return
    try:
        from java import jclass
        SensorManager = jclass("android.hardware.SensorManager")
        Handler = jclass("android.os.Handler")
        original = SensorManager.registerListener

        def _guarded_register(self, *args):
            try:
                argc = len(args)
                if argc == 3:
                    return original(self, args[0], args[1], args[2], _get_sensor_handler())
                if argc == 4:
                    fourth = args[3]
                    if fourth is None:
                        return original(self, args[0], args[1], args[2], _get_sensor_handler())
                    if isinstance(fourth, int):
                        return original(self, args[0], args[1], args[2], fourth, _get_sensor_handler())
                if argc == 5 and args[4] is None:
                    return original(self, args[0], args[1], args[2], args[3], _get_sensor_handler())
            except Exception:
                pass
            return original(self, *args)

        SensorManager.registerListener = _guarded_register
        _sensor_guard_installed = True
    except Exception:
        pass

def set_security_enforced(value):
    security.set_enforce(value)

def last_error(plugin_id):

    return _errors.get(plugin_id, "")

def security_report(path, check=True):
    target = path
    report = security.scan(path, check=check)
    blocked = _security_blocked.get(os.path.abspath(path))
    if not report["requires_review"] and blocked:
        target = blocked
        report = security.scan(target, check=check)
        from finegram import libs
        if libs.review_root(target):
            report["requires_review"] = not report["approved"]
    try:
        subject = read_metadata(target).get("name")
    except Exception:
        subject = None
    report["subject"] = subject or os.path.basename(target)
    return json.dumps(report, ensure_ascii=False)

def approve_security(path, fingerprint):
    report = security.scan(path)
    target = path
    if not report["requires_review"]:
        target = _security_blocked.get(os.path.abspath(path), path)
    return security.approve(target, fingerprint)

def log(message):
    text = str(message)
    _recent.append(text)
    if _log_sink is not None:
        try:
            _log_sink.onPluginLog(text)
            return
        except Exception:
            pass
    print(text)

def recent_log():

    return "\n".join(_recent)

def clear_log():
    _recent.clear()

def read_metadata(path):

    from finegram import bundle
    if bundle.is_bundle(path):
        return bundle.read_metadata(path)

    meta = {}
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as handle:
            head = handle.read(32768)
            for match in _META_PATTERN.finditer(head):
                key = match.group("key")
                if key in _META_KEYS:
                    meta[key] = match.group("value")
            if "id" not in meta:
                rest = handle.read(4 * 1024 * 1024)
                if rest:
                    for match in _META_PATTERN.finditer(rest):
                        key = match.group("key")
                        if key in _META_KEYS and key not in meta:
                            meta[key] = match.group("value")
    except OSError as error:
        log(f"не удалось прочитать {path}: {error}")
        return meta

    if not re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}", meta.get("id", "")):
        return {}
    if "name" not in meta:
        meta["name"] = meta["id"]
    return meta

def metadata_json(path):

    return json.dumps(read_metadata(path), ensure_ascii=False)

def _module_name(plugin_id):
    return "finegram_plugin_" + re.sub(r"[^A-Za-z0-9_]", "_", plugin_id)

_plugins_dir = None
_ids_by_file = {}
_bundle_roots = {}
_bundle_scopes = {}
_plugin_aliases = {}
_root_packages = {}
_root_inits = {}

def _remember_dir(path):
    global _plugins_dir
    parent = os.path.dirname(os.path.abspath(path))
    if os.path.basename(parent) == "ElyxPlugins":
        parent = os.path.dirname(parent)
    if parent and os.path.isdir(parent):
        _plugins_dir = parent

def _alias(plugin_id, module):
    existing = sys.modules.get(plugin_id)
    owned = _plugin_aliases.get(plugin_id)
    if plugin_id.isidentifier() and (existing is None or existing is owned or getattr(existing, "__name__", None) == _module_name(plugin_id)):
        sys.modules[plugin_id] = module
        _plugin_aliases[plugin_id] = module

def _adapt_plugin_module(plugin_id, module):
    if plugin_id != "zwylib":
        return
    utils = getattr(module, "PluginUtils", None)
    if utils is None or getattr(utils, "__fg_paths__", False):
        return
    original = utils.get_plugin_path
    utils.get_plugin_path = staticmethod(lambda identifier: _plugin_file_for(identifier) or original(identifier))
    utils.__fg_paths__ = True

def _startup_dependencies(source):
    dependencies = []

    def collect(tree):
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                dependencies.extend(alias.name.split(".", 1)[0] for alias in node.names)
            elif isinstance(node, ast.ImportFrom) and node.level == 0 and node.module:
                dependencies.append(node.module.split(".", 1)[0])
            elif isinstance(node, ast.Assign) and any(isinstance(target, ast.Name) and target.id == "__dependencies__" for target in node.targets):
                if isinstance(node.value, (ast.List, ast.Tuple)):
                    dependencies.extend(item.value for item in node.value.elts if isinstance(item, ast.Constant) and isinstance(item.value, str))

    statement = []
    size = 0
    depth = 0
    candidate = False

    def finish():
        if not candidate or size > 8192:
            return
        try:
            code = tokenize.untokenize(statement).encode("utf-8")
            collect(security._parse_source(code, "<dependencies>"))
        except (SyntaxError, ValueError, TypeError, RecursionError, tokenize.TokenError):
            pass

    for token in security._source_tokens(source):
        if token.type in {tokenize.ENCODING, tokenize.COMMENT, tokenize.NL, tokenize.INDENT, tokenize.DEDENT}:
            continue
        value = token.string
        boundary = token.type in {tokenize.NEWLINE, tokenize.ENDMARKER} or value == ";" and depth == 0
        suite = value == ":" and depth == 0 and statement and statement[0][1] in {
            "if", "elif", "else", "for", "while", "with", "try", "except", "finally", "def", "class", "async"
        }
        if boundary or suite:
            finish()
            statement = []
            size = 0
            depth = 0
            candidate = False
            continue
        if token.type == tokenize.NAME and unicodedata.normalize("NFKC", value) in {"import", "from", "__dependencies__"}:
            candidate = True
        size += len(value) + 1
        if size <= 8192:
            statement.append((token.type, value))
        if token.type == tokenize.OP:
            if value in {"(", "[", "{"}:
                depth += 1
            elif value in {")", "]", "}"}:
                depth = max(0, depth - 1)
    return dependencies

def startup_order(paths):
    from finegram import bundle
    records = {}
    for path in paths:
        path = str(path)
        meta = read_metadata(path)
        identifier = meta.get("id")
        if not identifier or identifier in records:
            continue
        dependencies = []
        try:
            source_path = bundle.main_path(path) if bundle.is_bundle(path) else path
            with open(source_path, "rb") as handle:
                source = handle.read(2 * 1024 * 1024 + 1)
            if len(source) <= 2 * 1024 * 1024:
                dependencies = _startup_dependencies(source)
        except (OSError, SyntaxError, ValueError, TypeError, RecursionError, tokenize.TokenError):
            pass
        records[identifier] = (path, dependencies)
    result = []
    visiting = set()
    finished = set()
    for identifier in records:
        pending = [(identifier, False)]
        while pending:
            current, ready = pending.pop()
            if current in finished:
                continue
            if ready:
                finished.add(current)
                visiting.discard(current)
                result.append(records[current][0])
            elif current not in visiting:
                visiting.add(current)
                pending.append((current, True))
                pending.extend((dependency, False) for dependency in reversed(records[current][1]) if dependency in records and dependency not in visiting)
    return json.dumps(result, ensure_ascii=False)

def _plugin_file_for(plugin_id):
    if not _plugins_dir or not re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}", plugin_id):
        return None
    direct = os.path.join(_plugins_dir, plugin_id + ".plugin")
    if os.path.isfile(direct) and read_metadata(direct).get("id") == plugin_id:
        return direct
    try:
        names = os.listdir(_plugins_dir)
    except OSError:
        return None
    for name in names:
        if not name.endswith(".plugin"):
            continue
        path = os.path.join(_plugins_dir, name)
        known = _ids_by_file.get(path)
        if known is None:
            try:
                known = read_metadata(path).get("id") or ""
            except Exception:
                known = ""
            _ids_by_file[path] = known
        if known == plugin_id:
            return path
    return None

_BUNDLE_PACKAGE = "__bundle__"
_MODULE_SUFFIXES = (".py", ".pyc")
_DATA_SUFFIXES = (".json", ".yaml", ".yml", ".txt")
_EXTERNAL_ROOTS = frozenset((
    "android", "androidx", "android_utils", "base_plugin", "builtins", "client_utils", "com", "dalvik", "de",
    "elyx", "elyxcore", "file_utils", "finegram", "hook_utils", "importlib", "java", "javax", "kotlin", "org",
    "plugin_settings", "sys", "ui",
))

class _BundleScope:
    def __init__(self, top, root, package="", main=None):
        self.top = top
        self.root = os.path.abspath(root)
        self.package = tuple(part for part in package.split("/") if part)
        self.main = main
        self.alias = top + "." + _BUNDLE_PACKAGE if self.package else top
        self.builtins = dict(vars(builtins))
        self.builtins["__import__"] = self._import

    def has(self, parts):
        if any(not part or part == "__pycache__" for part in parts):
            return False
        path = os.path.join(self.root, *parts)
        if any(os.path.isfile(path + suffix) for suffix in _MODULE_SUFFIXES + _DATA_SUFFIXES):
            return True
        if not os.path.isdir(path):
            return False
        try:
            return any(name.endswith(_MODULE_SUFFIXES) for name in os.listdir(path))
        except OSError:
            return False

    def is_local(self, name, fromlist=()):
        parts = name.split(".")
        if parts[0] in _EXTERNAL_ROOTS:
            return False
        if self.has(parts):
            return True
        if not os.path.isdir(os.path.join(self.root, *parts)):
            return False
        return any(isinstance(item, str) and self.has(parts + item.split(".")) for item in fromlist or ())

    def canonical(self, fullname):
        prefix = self.top + "." + _BUNDLE_PACKAGE + "."
        if fullname.startswith(prefix):
            parts = tuple(fullname[len(prefix):].split("."))
            size = len(self.package)
            if not size or parts[:size] != self.package:
                return fullname
            rest = parts[size:]
            return self.top if rest in ((), (self.main,)) else ".".join((self.top,) + rest)
        if self.main and fullname == self.top + "." + self.main:
            return self.top
        return fullname

    def _beyond(self, name, package, level):
        if not self.package or package != self.top and not package.startswith(self.top + "."):
            return None
        inner = tuple(package.split(".")[1:])
        if inner[:1] == (_BUNDLE_PACKAGE,) or level - 1 <= len(inner):
            return None
        parts = self.package + inner
        if level - 1 > len(parts):
            return None
        target = parts[:len(parts) - level + 1] + tuple(part for part in name.split(".") if part)
        return ".".join((self.alias,) + target)

    def _import(self, name, globals=None, locals=None, fromlist=(), level=0):
        original = builtins.__import__
        if level > 0:
            package = (globals or {}).get("__package__") or ""
            target = self._beyond(name, package, level)
            if target is None:
                return original(name, globals, locals, fromlist, level)
            return original(target, globals, locals, fromlist, 0)
        if not name or not self.is_local(name, fromlist):
            return original(name, globals, locals, fromlist, level)
        target = self.alias + "." + name
        module = original(target, globals, locals, fromlist, 0)
        return module if fromlist else sys.modules[self.alias + "." + name.split(".", 1)[0]]

    def import_module(self, name):
        if self.is_local(name):
            return importlib.import_module(self.canonical(self.alias + "." + name))
        return importlib.import_module(name)

def _open_scope(top, root, package="", main=None):
    scope = _BundleScope(top, root, package, main)
    _bundle_roots[top] = scope.root
    _bundle_scopes[top] = scope
    if scope.package:
        name = scope.alias
        module = types.ModuleType(name)
        module.__path__ = [scope.root]
        module.__package__ = name
        module.__spec__ = importlib.machinery.ModuleSpec(name, None, is_package=True)
        module.__spec__.submodule_search_locations = module.__path__
        sys.modules[name] = module
    return scope

def _close_scope(top):
    _bundle_roots.pop(top, None)
    _bundle_scopes.pop(top, None)

def import_bundle_module(plugin_id, name, package=None):
    if name.startswith("."):
        if not package:
            raise TypeError("package is required for a relative import")
        return importlib.import_module(name, package)
    scope = _bundle_scopes.get(_module_name(plugin_id)) if plugin_id else None
    return scope.import_module(name) if scope is not None else importlib.import_module(name, package)

def owns_root_package(name):
    return name in _root_packages

class _DataModule(types.ModuleType):
    def __getitem__(self, key):
        return self._data[key]

    def get(self, key, default=None):
        return self._data.get(key, default)

    def __contains__(self, key):
        return key in self._data

    def __str__(self):
        return str(self._data)

class _BundleDataLoader:
    def __init__(self, path):
        self.path = path

    def create_module(self, spec):
        return None

    def exec_module(self, module):
        from finegram import bundle
        text = bundle._read_text(self.path)
        if self.path.endswith(".txt"):
            module.content = text
            return
        from elyxcore.utils import LazyDict
        data = bundle.parse_data(text, self.path)
        if not isinstance(data, dict):
            raise ImportError(f"{os.path.basename(self.path)}: данные должны быть словарём")
        module.__class__ = _DataModule
        module._data = data
        for key, value in data.items():
            setattr(module, str(key), LazyDict(value) if isinstance(value, dict) else value)

class _SameModuleLoader:
    def __init__(self, module):
        self._module = module
        self._spec = getattr(module, "__spec__", None)

    def create_module(self, spec):
        return self._module

    def exec_module(self, module):
        module.__spec__ = self._spec

class _ReviewedPluginLoader(importlib.machinery.SourceFileLoader):
    def __init__(self, fullname, path, root=None):
        super().__init__(fullname, path)
        self.review_root = root

    def exec_module(self, module):
        scope = _bundle_scopes.get(module.__name__.split(".", 1)[0]) if self.review_root else None
        if scope is not None:
            module.__dict__["__builtins__"] = scope.builtins
        super().exec_module(module)

    def get_code(self, fullname):
        source = self.get_data(self.path)
        if self.review_root:
            relative = os.path.relpath(os.path.realpath(self.path), os.path.realpath(self.review_root)).replace(os.sep, "/")
            report = security.require_reviewed(self.review_root, {relative: source})
        else:
            report = security.require_reviewed(self.path, source)
        self.fingerprint = report["fingerprint"]
        if _is_bytecode(self.path):
            return _bytecode(source, self.path)
        return self.source_to_code(source, self.path)

    def get_source(self, fullname):
        if _is_bytecode(self.path):
            return None
        return super().get_source(fullname)

def _is_bytecode(path):
    return os.path.splitext(path)[1].lower() == ".pyc"

def _bytecode(data, path):
    if len(data) < 16 or data[:4] != importlib.util.MAGIC_NUMBER:
        raise ImportError(
            f"{os.path.basename(path)}: байткод собран под другую версию Python, "
            f"в клиенте Python {sys.version_info.major}.{sys.version_info.minor}")
    code = marshal.loads(memoryview(data)[16:])
    if not isinstance(code, types.CodeType):
        raise ImportError(f"{os.path.basename(path)}: файл не содержит байткод модуля")
    return _located(code, os.path.splitext(path)[0] + ".py")

def _located(code, path):
    constants = tuple(_located(value, path) if isinstance(value, types.CodeType) else value
                      for value in code.co_consts)
    return code.replace(co_filename=path, co_consts=constants)

class _ReviewedBundleFinder:
    def find_spec(self, fullname, path=None, target=None):
        if path is None:
            init = _root_inits.get(fullname)
            root = _bundle_roots.get(fullname)
            if init is None or root is None or not os.path.isfile(init):
                return None
            security.require_reviewed(root)
            return importlib.util.spec_from_file_location(
                fullname, init, loader=_ReviewedPluginLoader(fullname, init, root), submodule_search_locations=[root])
        root = _bundle_roots.get(fullname.split(".", 1)[0])
        if root is None:
            return None
        from finegram import bundle
        if "__pycache__" in fullname.split("."):
            raise ImportError("Plugin bytecode caches cannot be imported")
        def contained(value):
            relative = os.path.relpath(os.path.realpath(value), os.path.realpath(root))
            return ("__pycache__" not in relative.replace(os.sep, "/").split("/")
                    and bundle._resolve(root, relative) is not None)
        if any(not contained(value) for value in path):
            raise ImportError("Plugin module is outside its reviewed bundle")
        security.require_reviewed(root)
        scope = _bundle_scopes.get(fullname.split(".", 1)[0])
        if scope is not None:
            same = scope.canonical(fullname)
            if same != fullname:
                return importlib.util.spec_from_loader(fullname, _SameModuleLoader(importlib.import_module(same)))
        spec = importlib.machinery.PathFinder.find_spec(fullname, path, target)
        if spec is None:
            return _data_spec(fullname, path, contained)
        if isinstance(spec.loader, (importlib.machinery.SourceFileLoader, importlib.machinery.SourcelessFileLoader)):
            if not contained(spec.origin):
                raise ImportError("Plugin module is outside its reviewed bundle")
            spec.loader = _ReviewedPluginLoader(fullname, spec.origin, root)
        elif spec.loader is not None or spec.submodule_search_locations is None:
            raise ImportError("Plugin modules must use reviewed Python source")
        if spec.submodule_search_locations is not None:
            if any(not contained(value) for value in spec.submodule_search_locations):
                raise ImportError("Plugin package is outside its reviewed bundle")
        return spec

def _data_spec(fullname, path, contained):
    tail = fullname.rpartition(".")[2]
    for directory in path:
        for suffix in _DATA_SUFFIXES:
            file = os.path.join(directory, tail + suffix)
            if os.path.isfile(file) and contained(file):
                return importlib.util.spec_from_loader(fullname, _BundleDataLoader(file), origin=file)
    return None

def _execute_plugin_file(plugin_id, path):

    report = security.require_reviewed(path)
    module_name = _module_name(plugin_id)
    try:
        stamp = os.path.getmtime(path)
    except OSError:
        stamp = None
    cached = sys.modules.get(module_name)
    if cached is not None and getattr(cached, "__fg_fingerprint__", None) == report["fingerprint"]:
        return cached
    loader = _ReviewedPluginLoader(module_name, path)
    spec = importlib.util.spec_from_file_location(module_name, path, loader=loader)
    if spec is None or spec.loader is None:
        return None
    module = importlib.util.module_from_spec(spec)
    sys.modules[module_name] = module
    try:
        spec.loader.exec_module(module)
    except Exception:
        sys.modules.pop(module_name, None)
        raise
    if stamp is not None:
        module.__fg_stamp__ = stamp
    module.__fg_fingerprint__ = loader.fingerprint
    _adapt_plugin_module(plugin_id, module)
    return module

class _ExistingModuleLoader:
    def __init__(self, module, plugin_id=None):
        self._module = module
        self._plugin_id = plugin_id

    def create_module(self, spec):
        return self._module

    def exec_module(self, module):
        if self._plugin_id and sys.modules.get(self._plugin_id) is module:
            _plugin_aliases[self._plugin_id] = module

class _PluginModuleLoader(_ExistingModuleLoader):
    def __init__(self, plugin_id, path):
        super().__init__(None, plugin_id)
        self._path = path

    def create_module(self, spec):
        self._module = sys.modules.get(_module_name(self._plugin_id))
        if self._plugin_id not in _loaded or self._module is None:
            raise ImportError(f"Сначала включите плагин {self._plugin_id}")
        return self._module

class _PluginImporter:

    def find_spec(self, fullname, path=None, target=None):
        if path is not None or "." in fullname or fullname.startswith("finegram_plugin_"):
            return None
        file = _plugin_file_for(fullname)
        module = sys.modules.get(_module_name(fullname))
        if file is not None:
            if fullname not in _loaded or module is None:
                if module is not None:
                    return None
                raise ImportError(f"Сначала включите плагин {fullname}")
            return importlib.util.spec_from_loader(fullname, _PluginModuleLoader(fullname, file))
        if module is None:
            return None
        return importlib.util.spec_from_loader(fullname, _PluginModuleLoader(fullname, None))

class _LibraryModuleLoader:
    def __init__(self, fullname, target, busy):
        self._fullname = fullname
        self._target = target
        self._busy = busy

    def _resolve(self, spec):
        self._busy.add(self._fullname)
        try:
            from finegram import libs
            if not libs.ensure(self._fullname):
                raise ModuleNotFoundError(f"No module named '{self._fullname}'", name=self._fullname)
            installed = _retry_after_install(self._fullname, self._target)
            if installed is None:
                raise ModuleNotFoundError(f"No module named '{self._fullname}'", name=self._fullname)
            spec.loader = installed.loader
            spec.origin = installed.origin
            spec.loader_state = installed.loader_state
            spec.submodule_search_locations = installed.submodule_search_locations
            spec.has_location = installed.has_location
            spec.cached = installed.cached
            return spec
        finally:
            self._busy.discard(self._fullname)

    def create_module(self, spec):
        return importlib.util.module_from_spec(self._resolve(spec))

    def exec_module(self, module):
        spec = self._resolve(module.__spec__)
        module.__loader__ = spec.loader
        module.__package__ = spec.parent
        if spec.submodule_search_locations is not None:
            module.__path__ = spec.submodule_search_locations
        if spec.has_location:
            module.__file__ = spec.origin
            module.__cached__ = spec.cached
        if spec.loader is not None:
            spec.loader.exec_module(module)

class _LibraryImporter:

    _busy = set()

    def find_spec(self, fullname, path=None, target=None):
        if path is not None or "." in fullname:
            return None
        if fullname in self._busy:
            return None
        if fullname in ("android", "androidx", "java", "javax", "dalvik", "com", "org", "kotlin"):
            return None
        return importlib.util.spec_from_loader(fullname, _LibraryModuleLoader(fullname, target, self._busy))

def _retry_after_install(fullname, target):
    from finegram import libs

    for finder in sys.meta_path:
        if isinstance(finder, _LibraryImporter):
            continue
        try:
            spec = finder.find_spec(fullname, None, target)
        except security.ReviewRequired:
            raise
        except Exception:
            if isinstance(finder, (_PluginImporter, libs._ReviewedLibraryFinder)):
                raise
            continue
        if spec is not None:
            return spec
    return None

if not any(isinstance(finder, _ReviewedBundleFinder) for finder in sys.meta_path):
    sys.meta_path.insert(0, _ReviewedBundleFinder())

if not any(isinstance(finder, _PluginImporter) for finder in sys.meta_path):
    sys.meta_path.append(_PluginImporter())

if not any(isinstance(finder, _LibraryImporter) for finder in sys.meta_path):
    sys.meta_path.append(_LibraryImporter())

_CLASS_REFLECTION = frozenset((
    "getName", "getSimpleName", "getCanonicalName", "getTypeName", "getSuperclass", "getInterfaces",
    "getDeclaredField", "getDeclaredFields", "getField", "getFields",
    "getDeclaredMethod", "getDeclaredMethods", "getMethod", "getMethods",
    "getDeclaredConstructor", "getDeclaredConstructors", "getConstructor", "getConstructors",
    "getDeclaredClasses", "getClasses", "getModifiers", "getClassLoader", "getComponentType",
    "isInterface", "isArray", "isEnum", "isPrimitive", "isInstance", "isAssignableFrom",
    "getEnumConstants", "cast"))

def _install_class_reflection():
    try:
        from java.chaquopy import JavaClass
    except Exception:
        return
    if getattr(JavaClass, "__fg_reflection__", False):
        return

    def __getattr__(cls, name):
        if name not in _CLASS_REFLECTION:
            raise AttributeError(name)
        return getattr(cls.getClass(), name)

    try:
        JavaClass.__getattr__ = __getattr__
        JavaClass.__fg_reflection__ = True
    except Exception:
        pass

_install_class_reflection()

def load(path):

    meta = read_metadata(path)
    plugin_id = meta.get("id") or ""
    if not plugin_id:
        log(f"плагин {os.path.basename(path)}: в метаданных нет id")
        return ""
    _remember_dir(path)
    _security_blocked.pop(os.path.abspath(path), None)
    try:
        review = security.require_reviewed(path)
    except security.ReviewRequired as error:
        _security_blocked[os.path.abspath(path)] = error.path
        _errors[plugin_id] = str(error)
        log(f"плагин {plugin_id}: {error}")
        return ""
    if plugin_id in _loaded:
        unload(plugin_id)

    module_name = _module_name(plugin_id)
    from finegram import bundle
    if bundle.is_bundle(path):
        return _load_bundle(path, plugin_id, module_name, meta)

    try:
        stamp = os.path.getmtime(path)
    except OSError:
        stamp = None

    cached = sys.modules.get(module_name)
    if cached is not None and getattr(cached, "__fg_fingerprint__", None) == review["fingerprint"]:

        module = cached
    else:
        try:

            loader = _ReviewedPluginLoader(module_name, path)
            spec = importlib.util.spec_from_file_location(module_name, path, loader=loader)
            if spec is None or spec.loader is None:
                log(f"плагин {plugin_id}: не удалось подготовить модуль")
                return ""
            module = importlib.util.module_from_spec(spec)
            sys.modules[module_name] = module
            spec.loader.exec_module(module)
            if stamp is not None:
                module.__fg_stamp__ = stamp
            module.__fg_fingerprint__ = loader.fingerprint
        except security.ReviewRequired as error:
            sys.modules.pop(module_name, None)
            _security_blocked[os.path.abspath(path)] = error.path
            _errors[plugin_id] = str(error)
            log(f"плагин {plugin_id}: {error}")
            return ""
        except ModuleNotFoundError as missing:

            from finegram import libs
            if missing.name and libs.ensure(missing.name):
                try:
                    module = importlib.util.module_from_spec(spec)
                    sys.modules[module_name] = module
                    spec.loader.exec_module(module)
                    if stamp is not None:
                        module.__fg_stamp__ = stamp
                    module.__fg_fingerprint__ = loader.fingerprint
                except security.ReviewRequired as error:
                    sys.modules.pop(module_name, None)
                    _security_blocked[os.path.abspath(path)] = error.path
                    _errors[plugin_id] = str(error)
                    return ""
                except Exception:
                    _errors[plugin_id] = traceback.format_exc()
                    log(f"плагин {plugin_id} не запустился:\n{traceback.format_exc()}")
                    return ""
            else:
                _errors[plugin_id] = traceback.format_exc()
                log(f"плагин {plugin_id} не запустился:\n{traceback.format_exc()}")
                return ""
        except Exception:
            _errors[plugin_id] = traceback.format_exc()
            log(f"плагин {plugin_id} не запустился:\n{traceback.format_exc()}")
            return ""

    _adapt_plugin_module(plugin_id, module)
    _alias(plugin_id, module)
    return _activate(module, meta, path)

def _load_bundle(root, plugin_id, module_name, meta):

    from finegram import bundle
    security.require_reviewed(root)
    import elyx

    main = bundle.main_path(root)
    if not main:
        _errors[plugin_id] = "в сборке нет точки входа"
        log(f"плагин {plugin_id}: в сборке нет точки входа")
        return ""

    package_dir = os.path.dirname(main)
    elyx.register(plugin_id, root)

    previous = sys.modules.get(module_name)
    if previous is not None:
        _forget_package(module_name)

    _forget_root_package(plugin_id)
    try:
        init = os.path.join(root, "__init__.py")
        if plugin_id.isidentifier() and os.path.isfile(init) and sys.modules.get(plugin_id) is None:
            _open_scope(plugin_id, root)
            _root_inits[plugin_id] = init
            package_loader = _ReviewedPluginLoader(plugin_id, init, root)
            package_spec = importlib.util.spec_from_file_location(
                plugin_id, init, loader=package_loader, submodule_search_locations=[os.path.abspath(root)])
            package = importlib.util.module_from_spec(package_spec)
            sys.modules[plugin_id] = package
            _root_packages[plugin_id] = package
            package_loader.exec_module(package)
        relative = os.path.relpath(package_dir, os.path.realpath(root)).replace(os.sep, "/")
        _open_scope(module_name, root, "" if relative == "." else relative,
                    os.path.splitext(os.path.basename(main))[0])
        loader = _ReviewedPluginLoader(module_name, main, root)
        spec = importlib.util.spec_from_file_location(
            module_name, main, loader=loader, submodule_search_locations=[package_dir])
        if spec is None or spec.loader is None:
            log(f"плагин {plugin_id}: не удалось подготовить сборку")
            return ""
        module = importlib.util.module_from_spec(spec)
        sys.modules[module_name] = module
        spec.loader.exec_module(module)
    except security.ReviewRequired as error:
        _security_blocked[os.path.abspath(root)] = error.path
        _errors[plugin_id] = str(error)
        log(f"плагин {plugin_id}: {error}")
        _forget_package(module_name)
        _forget_root_package(plugin_id)
        return ""
    except Exception:
        _errors[plugin_id] = traceback.format_exc()
        log(f"плагин {plugin_id} не запустился:\n{traceback.format_exc()}")
        _forget_package(module_name)
        _forget_root_package(plugin_id)
        return ""

    _adapt_plugin_module(plugin_id, _live_root_package(plugin_id) or module)
    _alias(plugin_id, module)
    return _activate(module, meta, root)

def _live_root_package(plugin_id):
    init = _root_inits.get(plugin_id)
    current = sys.modules.get(plugin_id)
    if init is not None and current is not None and getattr(current, "__file__", None) == init:
        return current
    return _root_packages.get(plugin_id)

def _activate(module, meta, path):
    plugin_id = meta["id"]
    instance = None
    activation = object()
    _activations[plugin_id] = activation
    module.__fg_activation__ = (plugin_id, activation)
    context = _callback_owner.set(module.__fg_activation__)
    try:
        instance = _instantiate(module, meta, path)
        if instance is None:
            raise ValueError("в файле нет класса плагина")
        instance.on_load()
    except security.ReviewRequired as error:
        _security_blocked[os.path.abspath(path)] = error.path
        _errors[plugin_id] = str(error)
    except Exception:
        _errors[plugin_id] = traceback.format_exc()
        log(f"плагин {plugin_id} упал при включении:\n{traceback.format_exc()}")
    else:
        _loaded[plugin_id] = instance
        _errors.pop(plugin_id, None)
        log(f"плагин {plugin_id} включён")
        return plugin_id
    finally:
        _callback_owner.reset(context)
    _activations.pop(plugin_id, None)
    if instance is not None:
        cleanup = _callback_owner.set(False)
        try:
            instance.on_unload()
        except Exception:
            pass
        finally:
            _callback_owner.reset(cleanup)
    unhook_all(plugin_id)
    forget_settings(plugin_id)
    _forget_plugin_module(plugin_id)
    return ""

def _forget_plugin_module(plugin_id):
    module_name = _module_name(plugin_id)
    module = sys.modules.get(module_name)
    owned = _plugin_aliases.pop(plugin_id, None)
    alias = sys.modules.get(plugin_id)
    if alias is not None and (alias is module or alias is owned):
        _forget_package(plugin_id)
    _forget_package(module_name)
    _forget_root_package(plugin_id)

def _forget_root_package(plugin_id):
    package = _root_packages.pop(plugin_id, None)
    init = _root_inits.pop(plugin_id, None)
    if package is None and init is None:
        return
    current = sys.modules.get(plugin_id)
    if current is not None and (current is package or init is not None and getattr(current, "__file__", None) == init):
        sys.modules.pop(plugin_id, None)
    prefix = plugin_id + "."
    for name in [name for name in sys.modules if name.startswith(prefix)]:
        sys.modules.pop(name, None)
    _close_scope(plugin_id)

def _forget_package(module_name):

    prefix = module_name + "."
    for name in [name for name in sys.modules if name == module_name or name.startswith(prefix)]:
        sys.modules.pop(name, None)
    _close_scope(module_name)

def _instantiate(module, meta, path):

    from finegram.plugin import FinegramPlugin
    from base_plugin import BasePlugin

    bases = (FinegramPlugin, BasePlugin)
    candidates = [attr for attr in vars(module).values()
                  if isinstance(attr, type) and issubclass(attr, bases) and attr not in bases]
    if not candidates:
        return None
    attr = next((candidate for candidate in candidates if candidate.__module__ == module.__name__), candidates[0])
    instance = attr()
    instance.id = meta.get("id", "")
    instance.name = meta.get("name", "")
    instance.version = meta.get("version", "")
    instance.author = meta.get("author", "")
    instance.description = meta.get("description", "")
    if os.path.isdir(path) and not hasattr(instance, "strings"):
        import elyx
        tables = elyx.strings_of(instance.id)
        if tables:
            instance.strings = tables
    return instance

def unload(plugin_id):
    flush_settings()
    instance = _loaded.pop(plugin_id, None)
    if instance is None:
        return False
    _activations.pop(plugin_id, None)
    cleanup = _callback_owner.set(False)
    try:
        instance.on_unload()
    except Exception:
        log(f"плагин {plugin_id} упал при выключении:\n{traceback.format_exc()}")
    finally:
        _callback_owner.reset(cleanup)

    unhook_all(plugin_id)
    forget_settings(plugin_id)
    _forget_plugin_module(plugin_id)
    log(f"плагин {plugin_id} выключен")
    return True

def loaded_ids():
    return list(_loaded.keys())

def is_loaded(plugin_id):
    return plugin_id in _loaded

def _read_settings():

    for path in (_settings_path, _backup_path()):
        if not path or not os.path.exists(path):
            continue
        try:
            with open(path, "r", encoding="utf-8") as handle:
                data = json.load(handle)
            if isinstance(data, dict):
                if path != _settings_path:
                    log("настройки плагинов взяты из запасной копии")
                return data
        except Exception:
            continue
    return {}

def _backup_path():
    return None if not _settings_path else _settings_path + ".bak"

def _plain(value):

    if value is None or isinstance(value, (bool, int, float, str)):
        return value
    if isinstance(value, dict):
        return {str(k): _plain(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_plain(v) for v in value]
    return str(value)

_settings_dirty = False
_settings_timer = None
_settings_lock = threading.RLock()
_SETTINGS_DELAY = 1.5

def _write_settings_now():
    global _settings_dirty
    with _settings_lock:
        if not _settings_path:
            return
        temp = _settings_path + ".tmp"
        backup_temp = _settings_path + ".bak.tmp"
        try:
            payload = json.dumps({k: _plain(v) for k, v in _settings.items()}, ensure_ascii=False)
            with open(temp, "w", encoding="utf-8") as handle:
                handle.write(payload)
                handle.flush()
                os.fsync(handle.fileno())
            previous = None
            if os.path.exists(_settings_path):
                try:
                    with open(_settings_path, "r", encoding="utf-8") as handle:
                        candidate = handle.read()
                    if isinstance(json.loads(candidate), dict):
                        previous = candidate
                except (OSError, ValueError):
                    pass
            if previous is not None:
                with open(backup_temp, "w", encoding="utf-8") as handle:
                    handle.write(previous)
                    handle.flush()
                    os.fsync(handle.fileno())
                os.replace(backup_temp, _backup_path())
            os.replace(temp, _settings_path)
            _settings_dirty = False
        except Exception as error:
            log("настройки плагинов не сохранились: " + str(error))
            for pending in (temp, backup_temp):
                try:
                    if os.path.exists(pending):
                        os.remove(pending)
                except OSError:
                    pass

def _write_settings():
    global _settings_dirty, _settings_timer
    with _settings_lock:
        _settings_dirty = True
        if _settings_timer is not None:
            return
        try:
            _settings_timer = threading.Timer(_SETTINGS_DELAY, _flush_settings)
            _settings_timer.daemon = True
            _settings_timer.start()
        except Exception:
            _settings_timer = None
            _write_settings_now()

def _flush_settings():
    global _settings_timer
    with _settings_lock:
        if _settings_timer is not None:
            _settings_timer.cancel()
            _settings_timer = None
        if _settings_dirty:
            _write_settings_now()

def flush_settings():

    _flush_settings()

def get_setting(plugin_id, key, default=None):
    with _settings_lock:
        return _settings.get(plugin_id, {}).get(key, default)

def all_settings(plugin_id):
    with _settings_lock:
        return dict(_settings.get(plugin_id, {}))

def clear_settings(plugin_id):
    with _settings_lock:
        if _settings.pop(plugin_id, None) is not None:
            _write_settings()

def set_setting(plugin_id, key, value):
    with _settings_lock:
        _settings.setdefault(plugin_id, {})[key] = value
        _write_settings()
    instance = _loaded.get(plugin_id)
    if instance is not None:
        try:
            instance.on_setting_changed(key, value)
        except Exception:
            log(f"плагин {plugin_id}: обработчик настройки упал:\n{traceback.format_exc()}")

_bridge = None

def set_bridge(bridge):
    global _bridge
    _bridge = bridge
    from finegram import tl_names
    tl_names.set_bridge(bridge)
    tl_names.install()

def _report(action):
    log(action + ":" + chr(10) + traceback.format_exc())

_name_subs = {}

_substring_subs = {}

_send_message_subs = []

def _push_flags():

    if _bridge is None:
        return
    try:
        names = ",".join(sorted(_name_subs.keys()))
        parts = ",".join(sorted(_substring_subs.keys()))
        _bridge.setDispatchNames(names, parts, bool(_send_message_subs))
    except Exception:
        pass

def add_name_hook(plugin_id, name, match_substring=False):

    if match_substring:
        subs = _substring_subs.setdefault(str(name), [])
    else:
        subs = _name_subs.setdefault(str(name), [])
    if plugin_id not in subs:
        subs.append(plugin_id)
    _push_flags()
    return True

def remove_name_hook(plugin_id, name):
    for storage in (_name_subs, _substring_subs):
        subs = storage.get(str(name))
        if subs and plugin_id in subs:
            subs.remove(plugin_id)
            if not subs:
                storage.pop(str(name), None)
    _push_flags()

def add_send_message_hook(plugin_id):
    if plugin_id not in _send_message_subs:
        _send_message_subs.append(plugin_id)
    _push_flags()
    return True

def _drop_subscriptions(plugin_id):
    with _notification_lock:
        notifications = _notification_subs.pop(plugin_id, ())
    for subscription in notifications:
        try:
            subscription.remove()
        except Exception:
            log("плагин " + str(plugin_id) + ": подписка на события не снялась")
    for storage in (_name_subs, _substring_subs):
        for name in list(storage.keys()):
            subs = storage[name]
            if plugin_id in subs:
                subs.remove(plugin_id)
            if not subs:
                storage.pop(name, None)
    _file_hooks.pop(plugin_id, None)
    try:
        import intents

        intents.remove_plugin_handlers(plugin_id)
    except Exception:
        pass
    if plugin_id in _send_message_subs:
        _send_message_subs.remove(plugin_id)
    _push_flags()

_CANCEL = "CANCEL"
_MODIFY = "MODIFY"
_MODIFY_FINAL = "MODIFY_FINAL"

def _strategy(result):

    if result is None:
        return ""
    value = getattr(result, "strategy", None)
    if value is None:
        return ""
    text = str(value)
    return text.rsplit(".", 1)[-1].upper()

def _modified(result, field):

    name = _strategy(result)
    if name not in (_MODIFY, _MODIFY_FINAL):
        return None
    return getattr(result, field, None)

_SLOW_HANDLER_MS = 100

_slow_plugins = {}

class _watch:

    __slots__ = ("plugin_id", "started")

    def __init__(self, plugin_id):
        self.plugin_id = str(plugin_id or "?")
        self.started = 0.0

    def __enter__(self):
        self.started = time.monotonic()
        return self

    def __exit__(self, exc_type, exc_value, traceback_obj):
        spent = int((time.monotonic() - self.started) * 1000)
        if spent >= _SLOW_HANDLER_MS:
            stats = _slow_plugins.setdefault(self.plugin_id, [0, 0])
            stats[0] += 1
            if spent > stats[1]:
                stats[1] = spent
            log(f"плагин {self.plugin_id} держал поток {spent} мс")
        return False

def slow_plugins():

    return [f"{plugin_id}:{count}:{longest}"
            for plugin_id, (count, longest) in _slow_plugins.items()]

def forget_slow_plugin(plugin_id):
    _slow_plugins.pop(str(plugin_id), None)

def dispatch_request(name, account, request):

    replacement = None
    for plugin in _subscribers(name):
        handler = getattr(plugin, "pre_request_hook", None)
        if handler is None:
            continue
        try:
            with _watch(getattr(plugin, "id", "?")):
                result = handler(name, account, request)
        except Exception:
            _report("плагин " + str(getattr(plugin, "id", "?")) + ": обработчик запроса упал")
            continue
        kind = _strategy(result)
        if kind == _CANCEL:
            return [True, None]
        changed = _modified(result, "request")
        if changed is not None:
            replacement = changed
            request = changed
        if kind == _MODIFY_FINAL:
            break
    return [False, replacement]

def dispatch_response(name, account, response, error):

    new_response = None
    new_error = None
    for plugin in _subscribers(name):
        handler = getattr(plugin, "post_request_hook", None)
        if handler is None:
            continue
        try:
            with _watch(getattr(plugin, "id", "?")):
                result = handler(name, account, response, error)
        except Exception:
            _report("плагин " + str(getattr(plugin, "id", "?")) + ": обработчик ответа упал")
            continue
        changed = _modified(result, "response")
        if changed is not None:
            new_response = changed
            response = changed
        changed = _modified(result, "error")
        if changed is not None:
            new_error = changed
            error = changed
        if _strategy(result) == _MODIFY_FINAL:
            break
    return [new_response, new_error]

def dispatch_update(name, account, update):

    replacement = None
    for plugin in _subscribers(name):
        handler = getattr(plugin, "on_update_hook", None)
        if handler is None:
            continue
        try:
            with _watch(getattr(plugin, "id", "?")):
                result = handler(name, account, update)
        except Exception:
            _report("плагин " + str(getattr(plugin, "id", "?")) + ": обработчик обновления упал")
            continue
        kind = _strategy(result)
        if kind == _CANCEL:
            return [True, None]
        changed = _modified(result, "update")
        if changed is not None:
            replacement = changed
            update = changed
        if kind == _MODIFY_FINAL:
            break
    return [False, replacement]

def dispatch_send_message(account, params):

    replacement = None
    for plugin_id in list(_send_message_subs):
        plugin = _loaded.get(plugin_id)
        if plugin is None:
            continue
        handler = getattr(plugin, "on_send_message_hook", None)
        if handler is None:
            continue
        try:
            result = handler(account, params)
        except Exception:
            _report("плагин " + plugin_id + ": обработчик отправки упал")
            continue
        kind = _strategy(result)
        if kind == _CANCEL:
            return [True, None]
        changed = _modified(result, "params")
        if changed is not None:
            replacement = changed
            params = changed
        if kind == _MODIFY_FINAL:
            break
    return [False, replacement]

def _subscribers(name):
    text = str(name)
    ids = list(_name_subs.get(text, ()))
    for part, subscribers in _substring_subs.items():
        if part in text:
            ids.extend(subscriber for subscriber in subscribers if subscriber not in ids)

    result = []
    for plugin_id in ids:
        plugin = _loaded.get(plugin_id)
        if plugin is not None:
            result.append(plugin)
    return result

def _stage_active(hook, stage):
    flag = getattr(hook, "_fg_" + stage + "_active", None)
    if flag is not None:
        return bool(flag)
    inner = getattr(hook, "_inner", None)
    if inner is not None and inner is not hook:
        return _stage_active(inner, stage)
    name = stage + "_hooked_method"
    try:
        from base_plugin import BaseHook

        default = getattr(BaseHook, name, None)
        if default is not None and getattr(type(hook), name, None) is default and name not in getattr(hook, "__dict__", {}):
            return False
    except Exception:
        pass
    return getattr(hook, name, None) is not None

class _HookAdapter:

    def __init__(self, plugin_id, hook):
        self._plugin_id = plugin_id
        self._hook = hook
        self._replacement = getattr(hook, "replace_hooked_method", None)
        self._before = getattr(hook, "before_hooked_method", None)
        self._after = getattr(hook, "after_hooked_method", None)
        self.has_before = self._replacement is not None or (self._before is not None and _stage_active(hook, "before"))
        self.has_after = self._after is not None and _stage_active(hook, "after")

    def before(self, frame):

        replacement = self._replacement
        if replacement is not None:
            try:
                frame.setResult(replacement(_wrap_call(frame)))
            except Exception:
                _report("плагин " + str(self._plugin_id) + ": замена метода упала")
            return
        self._call(self._before, "before_hooked_method", frame)

    def after(self, frame):
        self._call(self._after, "after_hooked_method", frame)

    def _call(self, handler, method_name, frame):
        if handler is None:
            return
        try:
            result = handler(_wrap_call(frame))
        except Exception:
            _report("плагин " + str(self._plugin_id) + ": " + method_name + " упал")
            return

        if result is not None and getattr(result, "strategy", 0) == _CANCEL:
            try:
                frame.setResult(None)
            except Exception:
                pass

def hook_member(plugin_id, member, hook):

    if _bridge is None:
        log("хуки недоступны: мост не готов")
        return 0
    try:
        adapter = _HookAdapter(plugin_id, hook)
        staged = getattr(_bridge, "hookMemberStages", None)
        if staged is not None:
            return int(staged(plugin_id, member, adapter, adapter.has_before, adapter.has_after))
        return int(_bridge.hookMember(plugin_id, member, adapter))
    except Exception:
        _report("не удалось перехватить метод")
        return 0

def unhook_member(token):
    if _bridge is None or not token:
        return
    try:
        _bridge.unhookOne(int(token))
    except Exception:
        _report("не снять перехват")

def add_hook(plugin_id, class_name, method_name, param_types, hook):

    if _bridge is None:
        log("хуки недоступны: мост не готов")
        return False
    try:
        return bool(_bridge.hook(plugin_id, class_name, method_name,
                                 [str(t) for t in (param_types or [])],
                                 _HookAdapter(plugin_id, hook)))
    except Exception:
        _report("не удалось перехватить " + str(class_name) + "." + str(method_name))
        return False

def unhook_all(plugin_id):
    _drop_subscriptions(plugin_id)
    if _bridge is None:
        return
    try:
        _bridge.unhookAll(plugin_id)
    except Exception:
        _report("не удалось снять перехваты " + str(plugin_id))

def _owner_of(func):
    seen = set()
    while func is not None and id(func) not in seen:
        seen.add(id(func))
        namespace = getattr(func, "__globals__", None)
        if isinstance(namespace, dict) and namespace.get("__fg_activation__") is not None:
            return namespace["__fg_activation__"]
        module_name = getattr(func, "__module__", None)
        if module_name and module_name.startswith("finegram_plugin_"):
            for plugin_id, activation in list(_activations.items()):
                root = _module_name(plugin_id)
                if module_name == root or module_name.startswith(root + "."):
                    return plugin_id, activation
        func = (getattr(func, "func", None)
                or getattr(getattr(func, "__self__", None), "_callback", None)
                or getattr(type(func), "__call__", None))
    return None

def _track_notification_subscription(subscription, owner):
    if owner is False:
        subscription.remove()
        return
    if not owner:
        return
    plugin_id, activation = owner
    with _notification_lock:
        if activation is None or _activations.get(plugin_id) is not activation:
            subscription.remove()
            return
        subscription._plugin_id = plugin_id
        _notification_subs.setdefault(plugin_id, set()).add(subscription)


def _untrack_notification_subscription(subscription):
    with _notification_lock:
        plugin_id = subscription._plugin_id
        subscription._plugin_id = None
        subscriptions = _notification_subs.get(plugin_id)
        if subscriptions is not None:
            subscriptions.discard(subscription)
            if not subscriptions:
                _notification_subs.pop(plugin_id, None)


def _guard(func, owner=None):
    context = _callback_owner.get()
    if context is False:
        return func
    owner = owner or _owner_of(func) or context
    if owner is None:
        return func

    plugin_id, activation = owner

    def guarded(*args, **kwargs):
        if _activations.get(plugin_id) is not activation:
            log(f"плагин {plugin_id} выключен — отложенную работу пропускаем")
            return None
        token = _callback_owner.set(owner)
        try:
            return func(*args, **kwargs)
        finally:
            _callback_owner.reset(token)

    return guarded

def run_on_ui_thread(func, delay=0):
    if _bridge is None:
        return
    try:
        _bridge.runOnUiThread(_guard(func), int(delay or 0))
    except Exception:
        _report("не выполнить в потоке интерфейса")

def get_queue(queue_name):

    if _bridge is None:
        return None
    try:
        return _bridge.getQueue(str(queue_name))
    except Exception:
        return None

def run_on_queue(func, delay=0, queue_name="plugins"):
    if _bridge is None:
        return
    try:
        _bridge.runOnQueue(_guard(func), int(delay or 0), str(queue_name))
    except Exception:
        _report("не выполнить в фоновой очереди")

def find_class(class_name):

    try:
        if _bridge is not None:
            return _bridge.findClass(str(class_name))
        from java import jclass

        return jclass(str(class_name)).class_
    except Exception:
        return None

def load_dex(data, key=None):

    if not data:
        return None
    if _bridge is None:
        log("dex не загрузить: мост не готов")
        return None
    try:
        return _bridge.loadDex(bytes(data), None if key is None else str(key))
    except Exception:
        _report("не загрузить dex плагина")
        return None

def load_dex_class(loader, class_name):

    if loader is None or _bridge is None:
        return None
    try:
        return _bridge.loadDexClass(loader, str(class_name))
    except Exception:
        _report("в dex плагина нет класса " + str(class_name))
        return None

def unpack_payload(path, begin_marker, end_marker):

    try:
        with open(path or "", "r", encoding="utf-8", errors="ignore") as handle:
            body = handle.read()
    except OSError:
        return ""

    start = body.rfind(begin_marker)
    stop = body.rfind(end_marker)
    if start < 0 or stop < 0 or stop < start:
        return ""
    chunk = body[start + len(begin_marker):stop]
    return "".join(
        line.strip()[2:].strip()
        for line in chunk.splitlines()
        if line.strip().startswith("# ")
    )

def get_private_field(obj, field_name):
    if _bridge is None:
        return None
    try:
        return _bridge.getPrivateField(obj, str(field_name))
    except Exception:
        return None

def set_private_field(obj, field_name, value):
    if _bridge is None:
        return
    try:
        _bridge.setPrivateField(obj, str(field_name), value)
    except Exception:
        _report("не записать поле " + str(field_name))

def get_last_fragment():
    return None if _bridge is None else _bridge.getLastFragment()

def get_user_config(account=None):
    return None if _bridge is None else _bridge.getUserConfig(-1 if account is None else int(account))

def get_messages_controller(account=None):
    return None if _bridge is None else _bridge.getMessagesController(-1 if account is None else int(account))

def send_request(request, callback=None, account=None):
    if _bridge is None:
        return 0
    try:
        if callback is not None:
            callback = _guard(getattr(callback, "onResponse", callback))
        return _bridge.sendRequest(request, callback, -1 if account is None else int(account))
    except Exception:
        _report("запрос не отправлен")
        return 0

def show_bulletin(text, kind="info", icon=0):

    if _bridge is None:
        log(str(text))
        return
    try:
        _bridge.showBulletin(str(text), str(kind), int(icon or 0))
    except Exception:
        log(str(text))

def show_bulletin_two_line(title, subtitle, kind="info", icon=0):

    if _bridge is None:
        log(str(title) + ": " + str(subtitle))
        return
    try:
        _bridge.showBulletinTwoLine(str(title), str(subtitle), str(kind), int(icon or 0))
    except Exception:
        log(str(title) + ": " + str(subtitle))

def show_bulletin_with_button(text, button_text, on_click=None, icon=0, duration=5000):

    if _bridge is None:
        log(str(text))
        return
    try:
        _bridge.showBulletinWithButton(str(text), str(button_text),
                                       None if on_click is None else _guard(on_click),
                                       int(icon or 0), int(duration))
    except Exception:
        log(str(text))

def show_bulletin_undo(text, on_undo=None, subtitle=None):

    if _bridge is None:
        log(str(text))
        return
    try:
        _bridge.showBulletinUndo(str(text), None if subtitle is None else str(subtitle),
                                None if on_undo is None else _guard(on_undo))
    except Exception:
        log(str(text))

def show_error_dialog(text):

    if _bridge is None:
        log(str(text))
        return
    try:
        _bridge.showErrorDialog(str(text))
    except Exception:
        log(str(text))

def show_dialog(title, message, buttons=None):
    if _bridge is None:
        log(str(title) + ": " + str(message))
        return
    try:
        pressed = buttons or {}
        positive = pressed.get("positive")
        negative = pressed.get("negative")
        _bridge.showDialog(
            str(title), str(message),
            None if positive is None else str(positive[0]),
            None if positive is None or positive[1] is None else _guard(positive[1]),
            None if negative is None else str(negative[0]),
        )
    except Exception:
        _report("диалог не показан")

def copy_to_clipboard(text):
    if _bridge is None:
        return
    try:
        _bridge.copyToClipboard(str(text))
    except Exception:
        _report("не скопировать в буфер обмена")

def application_context():
    return None if _bridge is None else _bridge.applicationContext()

def menu_changed():

    if _bridge is None:
        return
    try:
        _bridge.menuItemsChanged()
    except Exception:
        pass

def _menu_allowed(item, context):

    condition = getattr(item, "condition", None)
    if condition is None:
        return True
    if not callable(condition):
        return bool(condition)
    try:
        if _accepts(condition, 1):
            return bool(condition(context))
        return bool(condition())
    except Exception:
        return False

def _menu_context(context):
    if context is None:
        return {}
    if isinstance(context, dict):
        return context
    try:
        return dict(context)
    except (AttributeError, TypeError, ValueError):
        pass
    keys = context.keySet().toArray()
    return {str(keys[index]): context.get(keys[index]) for index in range(len(keys))}

def _menu_type_name(kind):
    value = getattr(kind, "value", kind)
    if not isinstance(value, str):
        value = getattr(kind, "name", value)
    return str(value or "").rsplit(".", 1)[-1].lower()

def menu_items_json(kind=None, context=None, include_hidden=False):

    wanted = None if kind is None else _menu_type_name(kind)
    context = _menu_context(context)
    result = []
    for plugin_id, plugin in _loaded.items():
        getter = getattr(plugin, "get_menu_items", None)
        if getter is None:
            continue
        try:
            items = getter() or []
        except Exception:
            _report("плагин " + str(plugin_id) + ": пункты меню не собрались")
            continue
        for item in items:
            menu_type = _menu_type_name(getattr(item, "menu_type", ""))
            if wanted is not None and menu_type != wanted:
                continue
            if not include_hidden and not _menu_allowed(item, context):
                continue
            result.append({
                "plugin": plugin_id,
                "id": str(getattr(item, "item_id", "")),
                "menu_type": menu_type,
                "text": str(getattr(item, "text", "")),
                "subtext": _text_or_none(getattr(item, "subtext", None)),
                "icon": _text_or_none(getattr(item, "icon", None)),
                "priority": int(getattr(item, "priority", 0) or 0),
            })
    result.sort(key=lambda entry: -entry["priority"])
    return json.dumps(result, ensure_ascii=False)

def _text_or_none(value):
    return None if value is None else str(value)

def _find_menu_item(plugin_id, item_id, text):

    plugin = _loaded.get(plugin_id)
    if plugin is None:
        return None
    getter = getattr(plugin, "get_menu_items", None)
    if getter is None:
        return None
    items = list(getter() or [])
    for item in items:
        if str(getattr(item, "item_id", "")) == str(item_id):
            return item
    if text:
        for item in items:
            if str(getattr(item, "text", "")) == str(text):
                return item
    return None

def _error_reason():

    lines = [line for line in traceback.format_exc().strip().splitlines() if line.strip()]
    return lines[-1].strip()[:160] if lines else ""

def menu_click(plugin_id, item_id, context=None, text=None):

    item = None
    for _ in range(4):
        try:
            item = _find_menu_item(plugin_id, item_id, text)
        except Exception:
            log("плагин " + str(plugin_id) + ": пункты меню не собрались\n" + traceback.format_exc())
            return "error:" + _error_reason()
        if item is not None:
            break
        time.sleep(0.05)
    if item is None:
        return "missing"
    handler = getattr(item, "on_click", None)
    if handler is None:
        return "missing"
    try:
        args = (_menu_context(context),)
    except Exception:
        log("плагин " + str(plugin_id) + ": контекст пункта меню не собрался\n" + traceback.format_exc())
        return "error:" + _error_reason()
    for count in range(len(args), -1, -1):
        if not _accepts(handler, count):
            continue
        activation = _activations.get(plugin_id)
        token = _callback_owner.set((plugin_id, activation) if activation is not None else None)
        try:
            handler(*args[:count])
            return "ok"
        except Exception:
            log("плагин " + str(plugin_id) + ": обработчик пункта меню упал\n" + traceback.format_exc())
            return "error:" + _error_reason()
        finally:
            _callback_owner.reset(token)
    _report("плагин " + str(plugin_id) + ": обработчик пункта меню не принимает столько аргументов")
    return "error:"

_method_hook_param = []

def _wrap_call(frame):

    try:
        if not _method_hook_param:
            from base_plugin import MethodHookParam

            _method_hook_param.append(MethodHookParam)
        return _method_hook_param[0](frame)
    except Exception:
        return frame

_file_hooks = {}
_file_hook_counter = [0]

def add_file_hook(plugin_id, extensions, on_click, name=None):

    if on_click is None:
        return None
    if isinstance(extensions, str):
        extensions = [extensions]
    normalized = {str(e).lower().lstrip(".") for e in (extensions or []) if e}
    if not normalized:
        return None

    _file_hook_counter[0] += 1
    handle = "%s:%d" % (plugin_id, _file_hook_counter[0])
    _file_hooks.setdefault(plugin_id, []).append({
        "handle": handle,
        "extensions": normalized,
        "callback": on_click,
        "name": name or handle,
    })
    _push_file_flags()
    return handle

def remove_file_hook(plugin_id, handle):
    hooks = _file_hooks.get(plugin_id)
    if not hooks:
        return
    _file_hooks[plugin_id] = [h for h in hooks if h["handle"] != handle]
    if not _file_hooks[plugin_id]:
        _file_hooks.pop(plugin_id, None)
    _push_file_flags()

def _push_file_flags():
    if _bridge is None:
        return
    try:
        _bridge.setFileHooksActive(bool(_file_hooks))
    except Exception:
        pass

def dispatch_file(file_name, path, message):

    extension = str(file_name or "").lower().rsplit(".", 1)
    extension = extension[1] if len(extension) == 2 else ""
    if not extension:
        return False

    for plugin_id, hooks in list(_file_hooks.items()):
        if plugin_id not in _loaded:
            continue
        for hook in hooks:
            if extension not in hook["extensions"]:
                continue
            try:
                if hook["callback"](path, message):
                    return True
            except TypeError:
                try:
                    if hook["callback"](path):
                        return True
                except Exception:
                    _report("плагин " + plugin_id + ": обработчик файла упал")
            except Exception:
                _report("плагин " + plugin_id + ": обработчик файла упал")
    return False

def set_intents_active(active):

    if _bridge is None:
        return
    try:
        _bridge.setIntentsActive(bool(active))
    except Exception:
        pass

def dispatch_intent(intent):

    try:
        import intents

        return bool(intents.dispatch_intent(intent))
    except Exception:
        _report("плагины не обработали намерение")
        return False

def plugin_instance(plugin_id):

    return _loaded.get(plugin_id)

def has_plugin(plugin_id):

    return plugin_id in _loaded

def get_dex_loader(stamp):

    if not stamp:
        return None
    store = getattr(sys, "_wsbypass_panel", None)
    if not isinstance(store, dict):
        return None
    entry = store.get(str(stamp))
    if isinstance(entry, (tuple, list)):
        return entry[0] if entry else None
    return entry

def share_dex_loader(stamp, loader):

    if not stamp or loader is None:
        return False
    store = getattr(sys, "_wsbypass_panel", None)
    if store is None:
        store = {}
        try:
            sys._wsbypass_panel = store
        except Exception:
            return False
    key = str(stamp)
    try:
        existing = store.get(key)
        existing_loader = existing[0] if isinstance(existing, (tuple, list)) and existing else existing
        if existing_loader is None:
            store[key] = loader
    except Exception:
        return False

    for name, module in list(sys.modules.items()):
        if not name.startswith("finegram_plugin_"):
            continue
        state = getattr(module, "_wsdash", None)
        if isinstance(state, dict):
            if state.get("loader") is None:
                state["loader"] = loader
            if state.get("tries"):
                state["tries"] = 0
    return True

def _module_of(plugin_id):

    module = sys.modules.get("finegram_plugin_" + re.sub(r"[^A-Za-z0-9_]", "_", str(plugin_id)))
    if module is not None:
        return module
    for name, candidate in list(sys.modules.items()):
        if getattr(candidate, "__id__", None) == plugin_id:
            return candidate
    return None

def prime_panel(plugin_id, methods):

    module = _module_of(plugin_id)
    if module is None:
        return False
    state = getattr(module, "_wsdash", None)
    if not isinstance(state, dict):
        return False
    try:
        for key in ("cls", "loader", "create", "active", "update", "toast", "isopen", "close"):
            value = methods.get(key)
            if value is not None:
                state[key] = value
        state["tries"] = 0
        state["error"] = ""
        return True
    except Exception:
        _report("плагин " + str(plugin_id) + ": не принял готовое окно")
        return False

def call_plugin(plugin_id, method, *args):

    plugin = _loaded.get(plugin_id)
    if plugin is None:
        return None
    handler = getattr(plugin, str(method), None)
    if handler is None or not callable(handler):
        return None
    try:
        return handler(*args)
    except Exception:
        _report("плагин " + str(plugin_id) + ": метод " + str(method) + " упал")
        return None

def plugin_error(plugin_id, method):

    plugin = _loaded.get(plugin_id)
    if plugin is None:
        return "плагин не запущен"
    handler = getattr(plugin, str(method), None)
    if handler is None or not callable(handler):
        return "у плагина нет " + str(method)
    try:
        handler()
        return ""
    except Exception:
        return traceback.format_exc()

_APP_EVENTS = {
    "app_start": "START", "start": "START", "started": "START",
    "app_stop": "STOP", "stop": "STOP", "stopped": "STOP",
    "app_pause": "PAUSE", "pause": "PAUSE", "paused": "PAUSE",
    "app_resume": "RESUME", "resume": "RESUME", "resumed": "RESUME",
    "account_switched": "ACCOUNT_SWITCHED",
}

def _app_event(event_type):

    from base_plugin import AppEvent

    name = _APP_EVENTS.get(str(event_type).lower(), None)
    if name is None:
        return str(event_type)
    return getattr(AppEvent, name, str(event_type))

def dispatch_app_event(event_type):

    event = _app_event(event_type)

    if str(event_type).lower() in ("app_pause", "pause", "paused", "app_stop", "stop", "stopped"):
        flush_settings()
    for plugin_id, plugin in list(_loaded.items()):
        handler = getattr(plugin, "on_app_event", None)
        if handler is None:
            continue
        try:
            handler(event)
        except Exception:
            _report("плагин " + plugin_id + ": обработчик события приложения упал")

def dispatch_updates(container_name, account, updates):

    replacement = None
    for plugin in _subscribers(container_name):
        handler = getattr(plugin, "on_updates_hook", None)
        if handler is None:
            continue
        try:
            result = handler(container_name, account, updates)
        except Exception:
            _report("плагин " + str(getattr(plugin, "id", "?")) + ": обработчик пачки обновлений упал")
            continue
        kind = _strategy(result)
        if kind == _CANCEL:
            return [True, None]
        changed = _modified(result, "updates")
        if changed is not None:
            replacement = changed
            updates = changed
        if kind == _MODIFY_FINAL:
            break
    return [False, replacement]

def export_settings(plugin_id):
    return all_settings(plugin_id)

def import_settings(plugin_id, values):
    if not values:
        return
    changes = {str(key): value for key, value in dict(values).items()}
    with _settings_lock:
        _settings.setdefault(plugin_id, {}).update(changes)
        _write_settings()
    plugin = _loaded.get(plugin_id)
    if plugin is not None:
        for key, value in changes.items():
            try:
                plugin.on_setting_changed(key, value)
            except Exception:
                _report("плагин " + str(plugin_id) + ": обработчик настройки упал")

def reload_settings(plugin_id):

    if _bridge is None:
        return
    try:
        _bridge.reloadPluginSettings(str(plugin_id))
    except Exception:
        pass

_settings_items = {}

_settings_seq = {}

_JAVA_ITEM_FIELDS = (
    "type", "text", "subtext", "key", "icon", "hint", "mask", "items",
    "defaultValue", "multiline", "maxLength", "min", "max", "accent", "red", "linkAlias",
)

_JAVA_ITEM_RENAME = {
    "defaultValue": "default",
    "maxLength": "max_length",
    "linkAlias": "link_alias",
    "min": "minimum",
    "max": "maximum",
}

def _java_item_to_dict(item):

    data = {}
    for field in _JAVA_ITEM_FIELDS:
        try:
            value = getattr(item, field)
        except Exception:
            continue
        if value is None:
            continue
        if field == "items":
            try:
                value = [str(entry) for entry in value]
            except Exception:
                continue
        elif not isinstance(value, (bool, int, float)):
            value = str(value)
        data[_JAVA_ITEM_RENAME.get(field, field)] = value
    if not data.get("type"):
        return None
    data.setdefault("clickable", data["type"] in ("text", "input", "selector"))
    data.setdefault("has_sub_fragment", False)
    data.setdefault("long_clickable", False)
    return data

def _item_to_dict(item):
    if hasattr(item, "to_dict"):
        return item.to_dict()
    if hasattr(item, "getClass"):
        return _java_item_to_dict(item)
    return dict(item)

def _describe(plugin_id, items):

    result = []
    for index, item in enumerate(items):
        data = _item_to_dict(item)
        if not data:
            continue
        data["kind"] = getattr(item, "kind", None) or data.get("type") or "text"
        data["index"] = index
        key = data.get("key")
        if key:
            data["value"] = get_setting(plugin_id, key, data.get("default"))
        result.append(data)
    return result

def _build(plugin_id, items, screen):

    items = list(items)
    model = json.dumps({"screen": screen, "items": _describe(plugin_id, items)},
                       ensure_ascii=False, default=str)
    _settings_items[(plugin_id, screen)] = items
    return model

def forget_settings(plugin_id):

    for key in [k for k in _settings_items if k[0] == plugin_id]:
        _settings_items.pop(key, None)
    _settings_seq.pop(plugin_id, None)

def settings_json(plugin_id):

    plugin = _loaded.get(plugin_id)
    if plugin is None:
        return "[]"
    builder = getattr(plugin, "create_settings", None)
    if builder is None:
        return "[]"
    try:
        items = builder() or []
        model = _build(plugin_id, items, 0)
    except Exception:
        log("плагин " + str(plugin_id) + ": настройки не собрались")
        return json.dumps({"error": "settings_build_failed"})

    keys = [k for k in _settings_items if k[0] == plugin_id and k[1] != 0]
    for key in sorted(keys, key=lambda item: item[1])[:-16]:
        _settings_items.pop(key, None)
    return model

def _screen_items(plugin_id, screen):
    return _settings_items.get((plugin_id, int(screen))) or []

def sub_settings_json(plugin_id, screen, index):

    items = _screen_items(plugin_id, screen)
    index = int(index)
    if index < 0 or index >= len(items):
        return "[]"
    builder = getattr(items[index], "create_sub_fragment", None)
    if builder is None:
        return "[]"
    try:
        nested = builder() or []
        number = int(_settings_seq.get(plugin_id, 0)) + 1
        model = _build(plugin_id, nested, number)
    except Exception:
        log("плагин " + str(plugin_id) + ": вложенный экран не собрался")
        return json.dumps({"error": "settings_build_failed"})
    _settings_seq[plugin_id] = number
    return model

def _accepts(handler, count):

    import inspect

    try:
        signature = inspect.signature(handler)
    except (TypeError, ValueError):
        return count == 0
    try:
        signature.bind(*range(count))
        return True
    except TypeError:
        return False

def _fire(plugin_id, handler, *args):
    return _fire_checked(plugin_id, handler, *args)[1]

def _fire_checked(plugin_id, handler, *args):
    for count in range(len(args), -1, -1):
        if not _accepts(handler, count):
            continue
        activation = _activations.get(plugin_id)
        token = _callback_owner.set((plugin_id, activation) if activation is not None else None)
        try:
            return True, handler(*args[:count])
        except Exception:
            log("плагин " + str(plugin_id) + ": обработчик нажатия или настройки упал\n" + traceback.format_exc())
            return False, None
        finally:
            _callback_owner.reset(token)
    _report("плагин " + str(plugin_id) + ": обработчик настроек не принимает столько аргументов")
    return False, None

def _pick_row(plugin_id, screen, index, title=None):

    items = _screen_items(plugin_id, screen)
    index = int(index)
    if not items:
        return None
    if title is None:
        return items[index] if 0 <= index < len(items) else None

    wanted = str(title)
    if 0 <= index < len(items) and str(getattr(items[index], "text", "")) == wanted:
        return items[index]
    for item in items:
        if str(getattr(item, "text", "")) == wanted:
            return item
    return items[index] if 0 <= index < len(items) else None

def settings_click(plugin_id, index, screen=0, view=None, title=None):

    item = _pick_row(plugin_id, screen, index, title)
    if item is None:
        return
    handler = getattr(item, "on_click", None)
    if handler is None:
        if getattr(item, "factory", None) is not None:
            _factory_click(plugin_id, item, view)
        return
    _fire(plugin_id, handler, view)

def _factory_owner(factory):
    try:
        owner = factory.owner()
    except Exception:
        return None
    return owner

def _factory_view(plugin_id, item, context):
    from java import jclass
    factory = item.factory
    try:
        setting = jclass("com.exteragram.messenger.plugins.models.CustomSetting")(item.factory_args)
        uitem = factory.create(None, setting, item.factory_args)
        account = int(jclass("org.telegram.messenger.UserConfig").selectedAccount)
        view = factory.createView(context, None, account, 0, None)
        if view is None:
            return None
        factory.bindView(view, uitem, bool(getattr(item, "divider", False)), None, None)
        item.__dict__["_fg_factory_item"] = uitem
        return view
    except Exception:
        _report("плагин " + str(plugin_id) + ": строка настроек от фабрики не нарисовалась\n" + traceback.format_exc())
        return None

def _factory_click(plugin_id, item, view):
    owner = _factory_owner(item.factory)
    handler = getattr(owner, "onClick", None) if owner is not None else None
    if handler is None:
        return
    uitem = item.__dict__.get("_fg_factory_item")
    _fire(plugin_id, lambda: handler(None, uitem, view))

def settings_long_click(plugin_id, index, screen=0, view=None):

    items = _screen_items(plugin_id, screen)
    index = int(index)
    if index < 0 or index >= len(items):
        return False
    handler = getattr(items[index], "on_long_click", None)
    if handler is None:
        return False
    _fire(plugin_id, handler, view)
    return True

def settings_changed(plugin_id, index, value, screen=0, title=None):

    item = _pick_row(plugin_id, screen, index, title)
    key = getattr(item, "key", None) if item is not None else None
    if key:
        set_setting(plugin_id, key, value)
    if item is None:
        return
    handler = getattr(item, "on_change", None)
    if handler is None:
        return
    _fire(plugin_id, handler, value)

def settings_view(plugin_id, screen, index, context):

    items = _screen_items(plugin_id, screen)
    index = int(index)
    if index < 0 or index >= len(items):
        return None
    item = items[index]
    builder = getattr(item, "create_view", None)
    if builder is None:
        if getattr(item, "factory", None) is not None:
            return _factory_view(plugin_id, item, context)
        return None
    try:
        view = builder(context)
    except Exception:
        _report("плагин " + str(plugin_id) + ": своя строка настроек не нарисовалась")
        return None
    binder = getattr(item, "bind_view", None)
    if binder is not None and view is not None:
        try:
            binder(view)
        except Exception:
            _report("плагин " + str(plugin_id) + ": своя строка настроек не обновилась")
    return view

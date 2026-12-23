# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md in this directory.
#
# Modified for Finegram, 2026-11-25. Not the original exteraGram version.
# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

from __future__ import annotations

import io
import traceback
from typing import Any, Callable

from android_utils import log as logcat
from client_utils import run_on_queue
from java import dynamic_proxy, jclass
from java.util import HashMap

_generated_classes: dict[tuple[Any, str, bool, Any], type] = {}


def gen(java_class, method_name: str, return_value: bool = False, default_value=None):
    if default_value and not return_value:
        raise ValueError("provide default_value only if return_value is True")
    key = (java_class, method_name, return_value, default_value)
    NewType = _generated_classes.get(key)
    if NewType:
        return NewType

    def _run(instance, *java_args):
        try:
            value = instance._fn(*java_args, *instance._args, **instance._kwargs)
            if return_value:
                return value
        except Exception:
            logcat("[ERROR] [ElyxCore] " + traceback.format_exc())
            if return_value:
                return default_value

    def __init__(self, fn, *args, **kwargs):
        self._fn = fn
        self._args = args
        self._kwargs = kwargs
        super(type(self), self).__init__()

    NewType = type('GeneratedProxyClass_' + java_class.__name__, (dynamic_proxy(java_class),), {
        '__init__': __init__,
        method_name: _run,
    })
    _generated_classes[key] = NewType
    return NewType


def gen2(java_class, return_value: bool = False, **methods):
    def _run(method: Callable):
        def _fn(instance, *java_args):
            try:
                value = method(*java_args, *instance._args, **instance._kwargs)
                if return_value:
                    return value
            except Exception:
                logcat("[ERROR] [ElyxCore] " + traceback.format_exc())

        return _fn

    def __init__(self, *args, **kwargs):
        self._args = args
        self._kwargs = kwargs
        super(type(self), self).__init__()

    return type('GeneratedProxyClass_' + java_class.__name__, (dynamic_proxy(java_class),), {
        '__init__': __init__,
        **{
            method_name: _run(method)
            for method_name, method in methods.items()
        },
    })


_mvel_compiled = {}


def mvel_execute(script: str, data=None, to_type=None, java_instance=None):
    if data is None or isinstance(data, dict):
        hashmap = hash_map(data or {})
    elif isinstance(data, HashMap):
        hashmap = data
    else:
        raise ValueError("data must be an instance of dict or java.util.HashMap")

    runner = jclass("com.th3nekit.finegram.plugins.FGMvel")
    if to_type is None and java_instance is None:
        return runner.execute(str(script), hashmap)

    runner.init()
    engine = jclass("org.mvel2.MVEL")
    compiled = _mvel_compiled.get(script)
    if compiled is None:
        if len(_mvel_compiled) >= 64:
            _mvel_compiled.clear()
        compiled = engine.compileExpression(script)
        _mvel_compiled[script] = compiled

    args = []
    if java_instance is not None:
        args.append(java_instance)
    args.append(hashmap)
    if to_type is not None:
        args.append(to_type)
    return engine.executeExpression(compiled, *args)


class LazyDict(dict):
    def __setattr__(self, key, value):
        self.__setitem__(key, value)

    def __getattr__(self, item):
        try:
            return self.__getitem__(item)
        except KeyError:
            raise AttributeError(item) from None


def safe_run_on_queue(fn):
    def _fn():
        try:
            fn()
        except Exception:
            logcat("[ERROR] [Elyx:RunOnQueue] " + traceback.format_exc())

    run_on_queue(_fn)


def safe_func(fn):
    def _fn(*args, **kwargs):
        try:
            return fn(*args, **kwargs)
        except Exception:
            logcat(f"[ERROR] [Elyx:SafeFunc] {fn.__name__}({args=}, {kwargs=}) failed" + traceback.format_exc())

    return _fn


def hash_map(dict_):
    hash_map_ = HashMap()
    for k, v in dict_.items():
        hash_map_.put(k, v)
    return hash_map_


def resize_image(image: bytes, width: int, height: int) -> bytes:
    from PIL import Image

    img = Image.open(io.BytesIO(image))
    resized_image = img.resize((width, height), Image.Resampling.LANCZOS)

    output = io.BytesIO()
    resized_image.save(output, format="PNG")
    return output.getvalue()

# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

from finegram import runtime

try:
    from java import jclass
except ImportError:
    jclass = None


def find_class(class_name):
    target = runtime.find_class(class_name)
    if target is None or jclass is None:
        return target
    try:
        return jclass(str(target.getName()))
    except Exception:
        return target


def get_private_field(obj, field_name):
    return runtime.get_private_field(obj, field_name)


def set_private_field(obj, field_name, value):
    runtime.set_private_field(obj, field_name, value)


def get_private_field_of_class(class_name, field_name):
    target = runtime.find_class(class_name)
    return None if target is None else runtime.get_private_field(target, field_name)


def load_dex(data, key=None):
    return runtime.load_dex(data, key)


def load_dex_class(loader, class_name):
    return runtime.load_dex_class(loader, class_name)


def unpack_payload(path, begin_marker, end_marker):
    return runtime.unpack_payload(path, begin_marker, end_marker)


def get_static_private_field(class_name, field_name):
    target = class_name if not isinstance(class_name, str) else runtime.find_class(class_name)
    return None if target is None else runtime.get_private_field(target, field_name)


def set_static_private_field(class_name, field_name, value):
    target = class_name if not isinstance(class_name, str) else runtime.find_class(class_name)
    if target is None:
        return False
    runtime.set_private_field(target, field_name, value)
    return True


def log(message):
    runtime.log(message)


def get_field(obj, field_name):
    return get_private_field(obj, field_name)


def get_method(target, method_name, *parameter_types):
    if isinstance(target, str):
        target = runtime.find_class(target)
    if target is None:
        return None
    if len(parameter_types) == 1 and isinstance(parameter_types[0], (list, tuple)):
        parameter_types = parameter_types[0]
    types = [runtime.find_class(t) if isinstance(t, str) else getattr(t, "class_", t) for t in parameter_types]
    cls = getattr(target, "class_", target)
    if not hasattr(cls, "getDeclaredMethod"):
        cls = cls.getClass()
    from java import jarray, jclass
    signature = jarray(jclass("java.lang.Class"))(types)
    missing = jclass("java.lang.NoSuchMethodException")
    while cls is not None:
        try:
            method = cls.getDeclaredMethod(method_name, signature)
            method.setAccessible(True)
            return method
        except missing:
            cls = cls.getSuperclass()
    return None


def set_field(obj, field_name, value):
    set_private_field(obj, field_name, value)


def jarray(element_type):
    from java import jarray as _jarray

    return _jarray(element_type)

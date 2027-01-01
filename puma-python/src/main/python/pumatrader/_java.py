# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""How this package calls Java: conversions, errors and the base of the wrapper classes."""

import math
from decimal import Decimal

try:
    from jep import findClass as java_class
except ImportError:
    raise ImportError("pumatrader only works inside the PumaTrader engine") from None

_JDecimal = java_class("io.pumatrader.core.Decimal")
_JError = java_class("java.lang.Error")
_JThrowable = java_class("java.lang.Throwable")
_JParams = java_class("io.pumatrader.core.Params")
_JParamValue = java_class("io.pumatrader.core.ParamValue")
_JParamNull = java_class("io.pumatrader.core.ParamValue$Null")
_JParamArray = java_class("io.pumatrader.core.ParamValue$Array")
_JParamObject = java_class("io.pumatrader.core.ParamValue$Obj")


class JavaError(BaseException):
    """A ``java.lang.Error`` on its way through Python.

    Not an ``Exception``, so strategy code does not catch it by accident.
    """

    def __init__(self, throwable):
        super().__init__(throwable.toString())
        self.throwable = throwable


def call(function, *args, error=None):
    """Calls a Java method and turns a Java exception into a Python one.

    The Python exception carries the Java message. Its type is ``error``, or Jep's choice, such as
    ``ValueError`` for an ``IllegalArgumentException``.
    """
    try:
        return function(*args)
    except Exception as e:
        throwable = e.args[0] if e.args else None
        if not isinstance(throwable, _JThrowable):
            raise
        if isinstance(throwable, _JError):
            raised = JavaError(throwable)
        else:
            raised = (error or type(e))(throwable.getMessage() or throwable.toString())
    raise raised


def check_type(value, expected):
    """Returns ``value`` if it is an instance of ``expected``."""
    if not isinstance(value, expected):
        raise TypeError(f"'{type(value).__name__}' object is not an instance of "
                        f"'{expected.__name__}'")
    return value


def to_java(value, expected):
    """The Java object of a wrapper of type ``expected``."""
    return check_type(value, expected)._java


def to_java_or_none(value, expected):
    """As ``to_java``, or None for None."""
    return None if value is None else check_type(value, expected)._java


def to_unsigned(value, bits):
    """An integer that fits ``bits`` bits without a sign."""
    if value < 0:
        raise OverflowError("can't convert negative int to unsigned")
    if value >> bits:
        raise OverflowError("number too large to fit in target type")
    return int(value)


def to_signed(value, bits):
    """An integer that fits ``bits`` bits, one of them for the sign."""
    if not -(1 << (bits - 1)) <= value < 1 << (bits - 1):
        raise OverflowError("int too big to convert")
    return int(value)


def to_float(value):
    """A real number as a float. A string is refused."""
    return math.ldexp(value, 0)


def decimal_from_java(value):
    """An engine decimal as a Python one, with the same scale."""
    return None if value is None else Decimal(value.toString())


def decimal_to_java(value):
    """Anything whose text is a number as an engine decimal, or None if it is not a number."""
    text = str(int(value)) if isinstance(value, int) else str(value)
    for parse in (_JDecimal.parse, _JDecimal.parseScientific):
        try:
            return call(parse, text)
        except Exception:
            continue
    return None


def _param_value(value):
    if value is None:
        return _JParamNull()
    if isinstance(value, dict):
        return _JParamValue.of(params_to_java(value))
    if isinstance(value, (list, tuple)):
        return _JParamArray([_param_value(item) for item in value])
    if isinstance(value, (bool, int, float, str)):
        return _JParamValue.of(value)
    raise TypeError(f"Unsupported params value of type '{type(value).__name__}'")


def params_to_java(params):
    """A dict of JSON-like values as engine params, or None for None."""
    if params is None:
        return None
    built = _JParams.empty()
    for key, value in check_type(params, dict).items():
        built = getattr(built, "with")(check_type(key, str), _param_value(value))
    return built


def params_from_java(params):
    """Engine params as a dict, or None for None."""
    if params is None:
        return None
    return {key: _param_from_java(value) for key, value in params.asMap().items()}


def _param_from_java(value):
    if isinstance(value, _JParamNull):
        return None
    if isinstance(value, _JParamArray):
        return [_param_from_java(item) for item in value.values()]
    if isinstance(value, _JParamObject):
        return params_from_java(value.value())
    return value.value()


def listed(convert):
    """A converter of a Java list to a Python one."""
    return lambda java: [convert(item) for item in java]


def text_map(java):
    """A Java map of strings as a dict."""
    return dict(java.items())


def unwrap(convert):
    """A converter of a Java ``Optional``: None if it is empty."""
    def converted(java):
        value = java.orElse(None)
        return None if value is None else convert(value)
    return converted


def unwrap_long(java):
    """A Java ``OptionalLong`` as an integer or None."""
    return java.getAsLong() if java.isPresent() else None


def class_name(java):
    """The simple name of a Java object's class."""
    return type(java).__name__


class Constant:
    """A property read from Java once, for a value that never changes."""

    def __init__(self, method, convert=None):
        self._method = method
        self._convert = convert

    def __set_name__(self, owner, name):
        self._name = name

    def __get__(self, instance, owner=None):
        if instance is None:
            return self
        value = getattr(instance._java, self._method)()
        if self._convert is not None and value is not None:
            value = self._convert(value)
        # Python finds the stored value first from now on, because this class has no __set__.
        instance.__dict__[self._name] = value
        return value


class Live:
    """A property read from Java on every use, for a value that events change."""

    def __init__(self, method, convert=None):
        self._method = method
        self._convert = convert

    def __get__(self, instance, owner=None):
        if instance is None:
            return self
        value = getattr(instance._java, self._method)()
        return value if self._convert is None or value is None else self._convert(value)


class Wrapper:
    """A read-only view of a Java object, which is in ``_java``."""

    @classmethod
    def from_java(cls, java):
        """The wrapper of ``java``, which must not be None."""
        instance = object.__new__(cls)
        instance.__dict__["_java"] = java
        return instance

    def __setattr__(self, name, value):
        raise AttributeError(f"'{type(self).__name__}' object does not support setting '{name}'")

    def __delattr__(self, name):
        raise AttributeError(f"'{type(self).__name__}' object does not support deleting '{name}'")

    def __str__(self):
        return self._java.toString()


class Value(Wrapper):
    """A wrapper of an immutable Java value, equal to others of its type by value."""

    def __eq__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self._java.equals(other._java)

    def __hash__(self):
        return self._java.hashCode()


class Ordered(Value):
    """A value with an order among its own type."""

    __hash__ = Value.__hash__

    def __lt__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self._java.compareTo(other._java) < 0

    def __le__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self._java.compareTo(other._java) <= 0

    def __gt__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self._java.compareTo(other._java) > 0

    def __ge__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self._java.compareTo(other._java) >= 0


class Enum(Wrapper):
    """The base of the enums. Each constant is one object, an attribute of its class."""

    def __new__(cls, value):
        return cls.from_str(value)

    @classmethod
    def from_java(cls, java):
        return cls._constants[java.name()]

    @classmethod
    def from_str(cls, data):
        """The constant with this name, in any case."""
        constant = cls._constants.get(check_type(data, str).upper())
        if constant is None:
            raise ValueError("Matching variant not found")
        return constant

    @classmethod
    def variants(cls):
        """All constants, in order."""
        return iter(cls._constants.values())

    def __eq__(self, other):
        if isinstance(other, int):
            return self.value == other
        return self is other if type(other) is type(self) else NotImplemented

    def __hash__(self):
        return self.value

    def __int__(self):
        return self.value

    def __str__(self):
        return self.name

    def __repr__(self):
        return f"{type(self).__name__}.{self.name}"

    def __reduce__(self):
        return type(self).from_str, (self.name,)


def enum(name, module, java_name=None, none_alias=None):
    """The wrapper class of a Java enum.

    ``none_alias`` is upstream's old name for a missing value, kept as an alias of None.
    """
    cls = type(name, (Enum,), {"__module__": module, "_constants": {}})
    constants = java_class(java_name or f"io.pumatrader.model.enums.{name}").values()
    for index, java in enumerate(constants):
        constant = object.__new__(cls)
        # A Java enum without values is numbered from zero, as upstream's is.
        value = java.value() if hasattr(java, "value") else index
        constant.__dict__.update(_java=java, name=java.name(), value=value)
        cls._constants[java.name()] = constant
        setattr(cls, java.name(), constant)
    if none_alias is not None:
        setattr(cls, none_alias, None)
    return cls

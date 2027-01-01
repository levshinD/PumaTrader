# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Upstream's names that the engine does not support yet."""


def unsupported(names):
    """Gives a class a method for each name, which raises an error that says what is missing.

    :param names: what is missing, and the methods that need it
    """
    def decorate(cls):
        for missing, methods in names.items():
            for name in methods:
                if name in cls.__dict__:
                    raise TypeError(f"{cls.__name__}.{name} is supported")
                setattr(cls, name, _method(cls, name, missing))
        return cls
    return decorate


def _method(cls, name, missing):
    def method(self, *args, **kwargs):
        raise NotImplementedError(f"{name} is not supported yet: the engine has no {missing}")
    method.__name__ = name
    method.__qualname__ = f"{cls.__qualname__}.{name}"
    method.__doc__ = f"Not supported yet: the engine has no {missing}."
    method.unsupported = missing
    return method

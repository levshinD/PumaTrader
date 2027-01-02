# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""How Java calls Python functions.

Each returns a failure instead of raising it, because Jep ends the whole process when a
``SystemExit`` reaches it.
"""

import traceback

from pumatrader._java import JavaError
from pumatrader._java import java_class

_JError = java_class("java.lang.Error")
_JFailure = java_class("io.pumatrader.python.PythonFailure")


def failure(error):
    """The Java value for an error that Python code raised."""
    cause = error
    seen = set()
    while cause is not None and id(cause) not in seen:
        if isinstance(cause, JavaError):
            return _JFailure(str(cause), cause.throwable)
        # An Error from a call that did not go through ``_java.call``, such as a property read.
        if cause.args and isinstance(cause.args[0], _JError):
            return _JFailure(str(cause), cause.args[0])
        seen.add(id(cause))
        cause = cause.__cause__ or cause.__context__
    summary = traceback.format_exception_only(error)[-1].strip()
    # The first frame is this module's own.
    frames = error.__traceback__.tb_next if error.__traceback__ else None
    details = "".join(traceback.format_exception(type(error), error, frames)).rstrip()
    text = f"{summary}\n{details}"
    return _JFailure(text.encode("utf-8", "backslashreplace").decode("utf-8"), None)


def entry(method, argument=None, result=None):
    """What Java calls to run a Python function.

    :param argument: turns the Java argument into the Python one, or None for no argument
    :param result: turns what the function returned into a Java value, or None to drop it
    """
    if argument is None:
        def run():
            try:
                returned = method()
                return None if result is None else result(returned)
            except BaseException as e:
                return failure(e)
    else:
        def run(java):
            try:
                method(argument(java))
            except BaseException as e:
                return failure(e)
            return None
    return run

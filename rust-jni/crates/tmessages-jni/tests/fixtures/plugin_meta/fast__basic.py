
"""Docstring"""
try:
    import missing
except Exception:
    pass

__id__ = "probe"
__name__ = "Probe"; __version__ = "1.0"
__description__ = (
    "first "
    "second"
)
__requirements__ = [
    "requests",  # comment
    "pillow",
]
__min_version__ = "12.0.0"

def setup():
    __id__ = "inner"

class Plugin:
    __author__ = "inner"

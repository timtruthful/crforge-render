"""Which files of the package are its row tables, for every bake that reads them."""

# The chaos (crazy arena) mode's row files, which the client loads only for that mode, through
# `chaos_manifest.toml` (crforge's 17.456.261206 client schema names it apart from the tables). They
# add rows and override none of the base files' (the scout's check on 17.456.261206), and no bake
# reads a chaos row, so the bakes skip them.
CHAOS_ROWS = "assets/csv_logic/chaos/"


class Refused(Exception):
    """The input holds something this bake does not handle."""


def table_csv(names, table):
    """A row table's CSV file in the package, by the table's name.

    Client 17.456 renamed a table's CSV `<table>_base.csv` where a TOML of the same name overrides
    it (`spells_characters_base.csv` beside `spells_characters.toml`: crforge's 17.456.261206 client
    schema registers both files for the table); 16.635 named it `<table>.csv`. The package holds one
    of the two, and either is the table; one with both, or neither, is refused rather than guessed.
    """
    found = [path for path in ("assets/csv_logic/%s_base.csv" % table, "assets/csv_logic/%s.csv" % table) if path in names]
    if len(found) != 1:
        raise Refused("table %s: %s" % (table, "both %s and %s" % tuple(found) if found else "no CSV in the package"))
    return found[0]


def row_tomls(names):
    """The package's row files, `csv_logic/**/*.toml` without the chaos mode's, sorted."""
    return [
        name for name in sorted(names)
        if name.startswith("assets/csv_logic/") and name.endswith(".toml") and not name.startswith(CHAOS_ROWS)
    ]

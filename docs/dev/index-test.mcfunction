# Vanilla Storage — the item index, checked after the diff scan has had time to run.
#
# Scheduled from smoke.mcfunction rather than run inline, because the whole point of the staggered scan is
# that it does not happen the instant a container changes (OVERVIEW §10). Install alongside it at
#   <world>/datapacks/vstest/data/vstest/function/index.mcfunction
#
# Read the [/vstorage] lines: the header is the measured scan cost the Diagnostics tab will show, and the
# per-cluster line is what the terminal would list.

say [vstest] --- item index result --- EXPECT cluster 10,-59,10: 3 item(s), 3/108 slots
vstorage index

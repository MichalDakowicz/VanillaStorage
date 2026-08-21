# Reads the measured scan cost after perf-test.mcfunction has built its network.
#
# Scheduled twice from that function: the first reading is cold (class loading, first capability resolution),
# the second is the steady state to compare against OVERVIEW §10's 0.5 ms per tick.

say [vstest] --- scan cost with the budget saturated ---
vstorage index

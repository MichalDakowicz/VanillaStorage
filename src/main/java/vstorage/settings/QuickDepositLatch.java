package vstorage.settings;

/** Requires a new press after release, including keys held while opening a terminal (OVERVIEW §7). */
public final class QuickDepositLatch {
    private boolean held;

    public QuickDepositLatch(boolean heldOnOpen) {
        this.held = heldOnOpen;
    }

    public boolean press() {
        if (this.held) return false;
        this.held = true;
        return true;
    }

    public void release() {
        this.held = false;
    }
}

package dev.jebol.domain.value;

public abstract class ProtectableStorage {

    private Protection protection = Protection.OPEN;

    public boolean isProtected() {
        return protection.refusesChange();
    }

    public void changeProtection(Protection wanted) {
        this.protection = protection.changeTo(wanted);
    }

    private long changesAdmitted;

    public long changesAdmitted() {
        return changesAdmitted;
    }

    protected void admitChange() {
        if (isProtected()) {
            throw new ProtectedFromChange();
        }
        countChange();
    }

    protected void countChange() {
        changesAdmitted++;
    }
}

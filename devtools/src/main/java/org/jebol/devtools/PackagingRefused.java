package org.jebol.devtools;

public class PackagingRefused extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public PackagingRefused(String because) {
        super(because);
    }
}

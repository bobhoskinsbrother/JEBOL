package dev.jebol.optional.product;

import dev.jebol.domain.eval.OptionalProduct;

public final class BulkProduct implements OptionalProduct {

    @Override
    public String name() {
        return "Bulk";
    }
}

package com.mcollection.erp.accounting;

import java.util.LinkedHashMap;
import java.util.Map;

/** Ordered string-keyed map builder for payloads/responses with >10 entries. */
public final class Payload {

    private Payload() {}

    public static Map<String, Object> of(Object... kv) {
        if (kv.length % 2 != 0) throw new IllegalArgumentException("odd number of arguments");
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}

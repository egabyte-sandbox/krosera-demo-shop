package com.krosera.demoshop.logging;

import de.siegmar.logbackgelf.GelfEncoder;

/**
 * The structured record of the shop: GELF with the request's MDC and the fields below. One list for the shipped records
 * (profile "gelf") and the ones the tests print (profile "test"), so dropping a field here shows in both (EGMS-3195).
 * The values come from the logger context ({@code springProperty scope="context"} in logback-spring.xml).
 */
public class RecordEncoder extends GelfEncoder {

    private boolean versionFields = true;

    /** False drops version and commit from every record (profile "noversion", REQ-ING-006). */
    public void setVersionFields(boolean versionFields) {
        this.versionFields = versionFields;
    }

    @Override
    public void start() {
        addStaticField("service:krosera-demo-shop");
        addStaticField("env:" + property("DEMO_ENV"));
        if (versionFields) {
            addStaticField("version:" + property("DEMO_VERSION"));
            addStaticField("commit:" + property("DEMO_COMMIT"));
        }
        super.start();
    }

    private String property(String name) {
        String value = getContext().getProperty(name);
        return value == null || value.isBlank() ? "unknown" : value;
    }
}

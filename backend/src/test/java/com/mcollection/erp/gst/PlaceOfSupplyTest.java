package com.mcollection.erp.gst;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaceOfSupplyTest {

    @Test
    void registeredRecipient_placeOfSupplyIsTheirRegisteredState() {
        PlaceOfSupply.Decision d = PlaceOfSupply.determine(true, "07", "29", "29", false, false);
        assertEquals("B2B", d.supplyType());
        assertEquals("07", d.posStateCode(), "registered recipient's state wins over ship-to");
        assertTrue(d.interState(), "KA → DL is inter-state");
    }

    @Test
    void unregisteredRecipient_shipToStateDecides() {
        PlaceOfSupply.Decision intra = PlaceOfSupply.determine(false, null, "29", "29", false, false);
        assertEquals("B2C", intra.supplyType());
        assertEquals("29", intra.posStateCode());
        assertFalse(intra.interState());
        PlaceOfSupply.Decision inter = PlaceOfSupply.determine(false, null, "07", "29", false, false);
        assertTrue(inter.interState());
    }

    @Test
    void export_zeroRatedRegardlessOfAddresses() {
        PlaceOfSupply.Decision d = PlaceOfSupply.determine(true, "29", "29", "29", true, false);
        assertEquals("EXPORT", d.supplyType());
        assertTrue(d.interState());
    }

    @Test
    void unionTerritoryCodes_recognized() {
        assertTrue(PlaceOfSupply.isUnionTerritory("26"));
        assertTrue(PlaceOfSupply.isUnionTerritory("07"));
        assertFalse(PlaceOfSupply.isUnionTerritory("29"));
    }
}

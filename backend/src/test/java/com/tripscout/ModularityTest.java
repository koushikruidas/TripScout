package com.tripscout;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {
    @Test
    void modulesHaveNoCyclesOrIllegalAccess() {
        ApplicationModules.of(TripScoutApplication.class).verify();
    }
}

package com.likers.ams.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionDatabaseGuardTest {

    @Test
    void acceptsALeastPrivilegeAccountWithAPassword() {
        assertThatCode(() -> new ProductionDatabaseGuard("ams_app", "secret"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsRoot() {
        assertThatThrownBy(() -> new ProductionDatabaseGuard("root", "secret"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("non-root");
    }

    @Test
    void rejectsAMissingPassword() {
        assertThatThrownBy(() -> new ProductionDatabaseGuard("ams_app", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD");
    }
}

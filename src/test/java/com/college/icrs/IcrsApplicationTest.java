package com.college.icrs;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IcrsApplicationTest {

    @Test
    void commandLineToolsStartWithRecoveryOff() {
        assertThat(IcrsApplication.withoutRecovery("--server.port=0"))
                .containsExactly("--server.port=0", "--icrs.ai.recovery-enabled=false");
    }
}

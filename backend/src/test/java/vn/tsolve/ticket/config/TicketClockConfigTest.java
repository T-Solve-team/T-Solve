package vn.tsolve.ticket.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class TicketClockConfigTest {

    @Test
    void clockUsesVietnamTimeZone_AC_002_7() {
        assertThat(new TicketClockConfig().clock().getZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
    }
}

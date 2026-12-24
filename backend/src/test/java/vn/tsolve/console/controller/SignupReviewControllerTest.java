package vn.tsolve.console.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.dto.SignupApproveRequest;
import vn.tsolve.console.dto.SignupApproved;
import vn.tsolve.console.dto.SignupRejectRequest;
import vn.tsolve.console.dto.SignupRejected;
import vn.tsolve.console.service.SignupReviewService;

class SignupReviewControllerTest {

    private final SignupReviewService service = mock(SignupReviewService.class);
    private final SignupReviewController controller = new SignupReviewController(service);
    private final SignupReviewController.Actions actions = new SignupReviewController.Actions(service);
    private final Principal operator = () -> "operator@tsolve.io.vn";

    @Test
    void listsSignupsWithParsedPaging_AC_004_1() {
        when(service.list("OPEN", 1, 20)).thenReturn(Page.empty());

        var response = controller.listSignups("OPEN", "1", "20");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getContent()).isEmpty();
        verify(service).list("OPEN", 1, 20);
    }

    @ParameterizedTest
    @CsvSource({"abc, 20, page", "0, xyz, size"})
    void rejectsNonNumericPaging_AC_004_1(String page, String size, String field) {
        assertThatThrownBy(() -> controller.listSignups("OPEN", page, size))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getField()).isEqualTo(field);
                });
        verifyNoInteractions(service);
    }

    @Test
    void approvesSignupAsOperator_AC_004_2() {
        UUID id = UUID.randomUUID();
        when(service.approve(id, 2, "operator@tsolve.io.vn")).thenReturn(new SignupApproved("acme"));

        assertThat(actions.approveSignup(id, new SignupApproveRequest(2), operator))
                .isEqualTo(new SignupApproved("acme"));
        verify(service).approve(id, 2, "operator@tsolve.io.vn");
    }

    @Test
    void rejectsSignupAsOperator_AC_004_8() {
        UUID id = UUID.randomUUID();
        when(service.reject(id, 2, "Not eligible", "operator@tsolve.io.vn")).thenReturn(new SignupRejected(true));

        assertThat(actions.rejectSignup(id, new SignupRejectRequest("Not eligible", 2), operator))
                .isEqualTo(new SignupRejected(true));
        verify(service).reject(id, 2, "Not eligible", "operator@tsolve.io.vn");
    }
}

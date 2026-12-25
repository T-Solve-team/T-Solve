package vn.tsolve.common.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Creates the emitter of a live stream that another thread writes to. */
public final class LiveStreamEmitters {

    private LiveStreamEmitters() {}

    /**
     * An emitter that already holds an opening comment. Spring writes what was sent before the controller returned on
     * the request thread, so that thread also writes the response headers. Without it the first event of a sender
     * thread writes them while the request thread adds the security headers, and Tomcat's headers are not thread-safe
     * (BUG-585).
     */
    public static SseEmitter open(long timeoutMs) {
        var emitter = new SseEmitter(timeoutMs);
        try {
            emitter.send(SseEmitter.event().comment("open"));
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible); // only queued: no response is attached yet
        }
        return emitter;
    }
}

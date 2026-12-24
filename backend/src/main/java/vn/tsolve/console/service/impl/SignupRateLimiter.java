package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.exception.SignupProblem;

public class SignupRateLimiter {
    // Check every budget before charging any. A blocked resend must not spend the IP's remaining allowance.
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
        local now = tonumber(ARGV[1])
        local wait = 0
        for i,key in ipairs(KEYS) do
            local window = tonumber(ARGV[2*i+1])
            local limit = tonumber(ARGV[2*i+2])
            redis.call('ZREMRANGEBYSCORE', key, '-inf', now-window)
            local count = redis.call('ZCARD',key)
            if count >= limit then
                local entry = redis.call('ZRANGE',key,count-limit,count-limit,'WITHSCORES')
                wait = math.max(wait,tonumber(entry[2])+window-now)
            end
        end
        if wait > 0 then return math.ceil(wait/1000) end
        for i,key in ipairs(KEYS) do
            redis.call('ZADD',key,now,ARGV[2])
            redis.call('PEXPIRE',key,ARGV[2*i+1])
        end
        return 0
        """, Long.class);
    private final StringRedisTemplate redis;
    private final ConsoleProperties settings;
    private final Clock clock;

    public SignupRateLimiter(StringRedisTemplate redis, ConsoleProperties settings, Clock clock) {
        this.redis = redis;
        this.settings = settings;
        this.clock = clock;
    }

    public void code(String email, String ip) {
        String key = SignupTokens.hash(email);
        reserve(
                new Window("resend", key, Duration.ofSeconds(settings.signupCodeResendSeconds()), 1),
                new Window("email", key, Duration.ofHours(1), settings.signupCodeMaxPerEmailHour()),
                new Window("ip", ip, Duration.ofHours(1), settings.signupCodeMaxPerIpHour()));
    }

    public void emailCheck(String ip) {
        reserve(new Window("check", ip, Duration.ofMinutes(1), settings.signupEmailCheckMaxPerIpMinute()));
    }

    /** The caller passes the token's hash, so the raw token never reaches Redis. */
    public void siteCheck(String tokenHash) {
        reserve(new Window("site", tokenHash, Duration.ofMinutes(1), settings.signupSiteCheckMaxPerTokenMinute()));
    }

    record Window(String kind, String key, Duration duration, int limit) {}

    void reserve(Window... windows) {
        List<String> keys = new ArrayList<>();
        List<String> args = new ArrayList<>();
        args.add(Long.toString(clock.millis()));
        args.add(UUID.randomUUID().toString());
        for (Window window : windows) {
            keys.add("signup:rl:" + window.kind() + ":" + window.key());
            args.add(Long.toString(window.duration().toMillis()));
            args.add(Integer.toString(window.limit()));
        }
        Long retry = redis.execute(RESERVE, keys, args.toArray());
        if (retry == null) throw new IllegalStateException("No rate limit result");
        if (retry > 0) throw SignupProblem.limited(retry);
    }
}

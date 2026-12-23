package vn.tsolve.console.service.impl;

import java.time.Duration;
import java.util.Hashtable;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.naming.Context;
import javax.naming.NamingException;
import javax.naming.directory.InitialDirContext;

public class MxLookup {
    private final Duration timeout;

    public MxLookup(Duration timeout) {
        this.timeout = timeout;
    }

    public boolean notGoogle(String domain) {
        // JNDI applies its timeout per nameserver. Bound the entire lookup as well.
        var task = new FutureTask<>(() -> lookup(domain));
        Thread.startVirtualThread(task);
        try {
            return !task.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return true;
        } catch (ExecutionException | TimeoutException failed) {
            return true;
        } finally {
            task.cancel(true);
        }
    }

    boolean lookup(String domain) throws NamingException {
        var env = new Hashtable<String, String>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
        env.put("com.sun.jndi.dns.timeout.initial", Long.toString(timeout.toMillis()));
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        var context = new InitialDirContext(env);
        try {
            var records =
                    context.getAttributes(domain + ".", new String[] {"MX"}).get("MX");
            if (records == null) return false;
            for (int i = 0; i < records.size(); i++) {
                if (google(records.get(i).toString())) return true;
            }
            return false;
        } finally {
            context.close();
        }
    }

    static boolean google(String record) {
        String host = record.strip()
                .toLowerCase(Locale.ROOT)
                .replaceFirst("^\\d+\\s+", "")
                .replaceFirst("\\.$", "");
        return host.endsWith(".google.com") || host.endsWith(".googlemail.com");
    }
}

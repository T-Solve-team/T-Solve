package vn.tsolve.ai.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import vn.tsolve.ai.dto.SensitiveKind;

final class SensitivePatterns {

    private static final String DNS_LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?";
    private static final String EMAIL_USER_CHAR = "[A-Za-z0-9.!#$%&'*+/=?^_\\x60{|}~-]";
    private static final List<Rule> RULES = List.of(
            rule(SensitiveKind.PASSWORD, "(?iU)\\b(?:password|passwd|pwd|mật khẩu|mat khau)\\h*[:=]\\h*\\S+"),
            rule(SensitiveKind.API_KEY_OR_TOKEN, "\\b(?i:Bearer)\\h+[A-Za-z0-9._~+/-]+=*"),
            rule(
                    SensitiveKind.API_KEY_OR_TOKEN,
                    "(?<![\\w-])eyJ[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+(?![\\w-]|\\.[\\w-])"),
            rule(SensitiveKind.API_KEY_OR_TOKEN, "\\bAKIA[A-Z0-9]{16}\\b"),
            rule(SensitiveKind.API_KEY_OR_TOKEN, "\\bgh[pousr]_[A-Za-z0-9]{36,}\\b"),
            rule(SensitiveKind.API_KEY_OR_TOKEN, "\\bATATT[A-Za-z0-9_+/-]{20,}=*"),
            rule(SensitiveKind.API_KEY_OR_TOKEN, "(?iU)(?<![\\w-])[\\w-]*(?:key|token|secret)\\h*[:=]\\h*\\S{16,}"),
            rule(SensitiveKind.PRIVATE_KEY, "(?m)^-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----(?=\\h*$)"),
            rule(
                    SensitiveKind.CONNECTION_STRING,
                    "\\b[A-Za-z][A-Za-z0-9+.-]*://[^\\s:/@<>\"']+:[^\\s/@<>\"']+@"
                            + "(?:\\[[A-Fa-f0-9:.]+\\]|" + DNS_LABEL + "(?:\\." + DNS_LABEL + ")*)"
                            + "(?::\\d+)?(?:[/?#][^\\s<>\"']*)?"),
            rule(
                    SensitiveKind.EMAIL,
                    "(?<!" + EMAIL_USER_CHAR + ")" + EMAIL_USER_CHAR + "+@" + "(?:" + DNS_LABEL
                            + "\\.)+[A-Za-z]{2,}(?![\\w-]|\\.[\\w-])"),
            rule(SensitiveKind.PHONE_NUMBER, "(?<!\\d)(?:\\+?84|0)(?:[ .-]*\\d){9,10}(?!\\d)"),
            rule(SensitiveKind.NATIONAL_ID, "(?<!\\d)(?:\\d{12}|\\d{9})(?!\\d)"),
            rule(SensitiveKind.CARD_NUMBER, "(?<!\\d)\\d(?:[ -]*\\d){12,}+(?!\\d)"),
            rule(
                    SensitiveKind.INTERNAL_IP,
                    "(?<![\\d.])(?:10\\.\\d{1,3}|172\\.\\d{1,3}|192\\.168)(?:\\.\\d{1,3}){2}(?!\\d|\\.\\d)"),
            rule(
                    SensitiveKind.HOST_NAME,
                    "(?i)(?<![\\w.-])(?:" + DNS_LABEL + "\\.)+" + "(?:local|internal|corp|lan)(?![\\w-]|\\.[\\w-])"));

    private SensitivePatterns() {}

    static List<Match> find(String text) {
        List<Match> matches = new ArrayList<>();
        for (Rule rule : RULES) {
            Matcher matcher = rule.pattern().matcher(text);
            while (matcher.find()) {
                boolean valid =
                        switch (rule.kind()) {
                            case CARD_NUMBER -> passesLuhn(matcher.group());
                            case INTERNAL_IP -> isInternalIp(matcher.group());
                            default -> true;
                        };
                if (valid) {
                    matches.add(new Match(rule.kind(), matcher.start(), matcher.end()));
                }
            }
        }
        return matches;
    }

    private static boolean passesLuhn(String text) {
        int sum = 0;
        int digits = 0;
        boolean doubleDigit = false;
        for (int i = text.length() - 1; i >= 0; i--) {
            char character = text.charAt(i);
            if (character == ' ' || character == '-') {
                continue;
            }
            if (++digits > 19) {
                return false;
            }
            int digit = character - '0';
            if (doubleDigit) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }

    private static boolean isInternalIp(String address) {
        String[] octets = address.split("\\.");
        for (String octet : octets) {
            if (Integer.parseInt(octet) > 255) {
                return false;
            }
        }
        int second = Integer.parseInt(octets[1]);
        return !octets[0].equals("172") || (second >= 16 && second <= 31);
    }

    private static Rule rule(SensitiveKind kind, String regex) {
        return new Rule(kind, Pattern.compile(regex));
    }

    private record Rule(SensitiveKind kind, Pattern pattern) {}

    record Match(SensitiveKind kind, int start, int end) {}
}

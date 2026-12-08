package vn.tsolve.ai.dto;

public enum SensitiveKind {
    PASSWORD,
    API_KEY_OR_TOKEN,
    PRIVATE_KEY,
    CONNECTION_STRING,
    EMAIL,
    PHONE_NUMBER,
    NATIONAL_ID,
    CARD_NUMBER,
    INTERNAL_IP,
    HOST_NAME,
    OTHER
}

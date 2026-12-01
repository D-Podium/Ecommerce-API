package com.michael.commerce.service;

final class IdempotencyKeys {

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9._:-]{8,100}$");

    private IdempotencyKeys() {}

    static String require(String key) {
        if (key == null || !VALID.matcher(key).matches()) {
            throw new BadRequestException(
                    "Idempotency-Key must be 8-100 characters (letters, digits, . _ : -)");
        }
        if (key.startsWith("sys-")) {
            throw new BadRequestException("Idempotency-Key must not start with 'sys-'");
        }
        return key;
    }
}
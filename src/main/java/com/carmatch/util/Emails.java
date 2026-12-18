package com.carmatch.util;

import java.util.Locale;

/**
 * Emails are stored and looked up in lowercase. Postgres compares text
 * case-sensitively, so otherwise A@x.com and a@x.com would be two accounts.
 */
public final class Emails {

    private Emails() {}

    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}

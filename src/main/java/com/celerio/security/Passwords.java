package com.celerio.security;

import org.mindrot.jbcrypt.BCrypt;

public final class Passwords {
    private Passwords() {
    }

    public static String hash(String password) {
        return BCrypt.hashpw(password, BCrypt.gensalt(12));
    }

    public static boolean verify(String password, String hash) {
        return password != null && hash != null && BCrypt.checkpw(password, hash);
    }
}

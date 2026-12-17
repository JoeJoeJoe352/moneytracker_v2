package com.starbuck.moneytracker.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class CookieUtil {

    /**
     * Authentikációs cookie neve
     */
    public static final String AUTH_COOKIE_NAME = "AUTH_TOKEN";

    /**
     * Jwt token lejárati ideje (7 nap jelenleg)
     */
    public static final int COOKIE_MAX_LIFETIME_SECONDS = 7 * 24 * 60 * 60;

    /**
     * Csak HTTPS-en küldhető-e a cookie. Alapból true; dev-ben false, hogy
     * a telefonról (http://<lan-ip>:3000) is működjön a bejelentkezés,
     * mert a böngésző a Secure cookie-t csak localhost-on fogadja el HTTP-n.
     */
    private final boolean secure;

    public CookieUtil(@Value("${app.cookie.secure:true}") boolean secure) {
        this.secure = secure;
    }

    /**
     * Visszaad egy ResponseCookie objektumot, ami a JWT tokenből készül
     *
     * @param jwtToken
     * @return
     */
    public ResponseCookie getJwtCookie(String jwtToken) {
        ResponseCookie cookie = ResponseCookie.from(AUTH_COOKIE_NAME, jwtToken)
                .httpOnly(true)
                .secure(secure) // true esetén csak HTTPS-en keresztül küldhető
                .path("/") // Az egész oldal a szkópja a sütinek
                .maxAge(COOKIE_MAX_LIFETIME_SECONDS) // 7 nap
                .sameSite("Strict") // CSRF védelem
                .build();
        return cookie;
    }

    /**
     * Session törlő cookie elkészítése
     * Ez egy azonnal lejáró süti, ami a böngészőből törli a meglévő sütit
     *
     * @return
     */
    public ResponseCookie getJwtSessionDestroyCookie() {
        ResponseCookie expiredCookie = ResponseCookie.from(AUTH_COOKIE_NAME, "")
                .path("/")
                .httpOnly(true)
                .secure(secure)
                .maxAge(0)
                .sameSite("Strict")
                .build();
        return expiredCookie;
    }
}

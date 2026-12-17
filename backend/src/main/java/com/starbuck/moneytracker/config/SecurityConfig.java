package com.starbuck.moneytracker.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.CommonsRequestLoggingFilter;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig implements WebMvcConfigurer {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private final JwtAuthenticationFilter jwtAuthFilter;

    /**
     * Engedélyezett frontend origin minták (vesszővel elválasztva, pl. "http://192.168.*.*:3000").
     * Dev-ben a LAN IP is kell, hogy telefonról is elérhető legyen az app.
     */
    private final String[] allowedOriginPatterns;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthFilter,
            @Value("${app.cors.allowed-origins:http://localhost:3000}") String[] allowedOriginPatterns) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.allowedOriginPatterns = allowedOriginPatterns;
    }

    /**
     * Security filter chain beállítása. Csak a regisztráció és bejelentkezés végpont publikus, minden más védett.
     * Stateless session management, JWT filter hozzáadása.
     *
     * @param HttpSecurity http
     * @return
     * @throws Exception
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(
                        auth -> auth.requestMatchers("/auth/register")
                                .permitAll() // Regisztráció végpont publikus
                                .requestMatchers("/auth/login")
                                .permitAll() // Bejelentkezés végpont publikus
                                .requestMatchers("/auth/logout")
                                .permitAll() // Kijelentkezés végpont publikus
                                .requestMatchers("/auth/isEmailExists")
                                .permitAll() // Email ellenőrzése végpont publikus
                                .anyRequest()
                                .authenticated() // minden más védett
                        )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * CORS beállítása, hogy a frontend el tudja érni a backend végpontjait
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns(allowedOriginPatterns) // app.cors.allowed-origins
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true); // backend fogadja a cookie-kat
    }

    /**
     * Api hívások loggolása a konzolra. Csak dev profilban aktív, mert
     * a request body-t is logolja (pl. login/register jelszavakat), ami
     * production logokba nem kerülhet.
     */
    @Bean
    @Profile("dev")
    public CommonsRequestLoggingFilter logFilter() {
        CommonsRequestLoggingFilter filter = new CommonsRequestLoggingFilter();
        filter.setIncludePayload(true);
        filter.setMaxPayloadLength(10000);
        filter.setIncludeHeaders(false);
        filter.setAfterMessagePrefix("REQUEST DATA: ");
        return filter;
    }
}

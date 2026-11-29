package com.nexo.authentication.api.config;

import com.nexo.authentication.domain.config.ApplicationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder(ApplicationProperties properties) {
        return new BCryptPasswordEncoder(properties.security().password().bcryptStrength());
    }
}

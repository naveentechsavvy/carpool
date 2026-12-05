package com.carpooling.config;

import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.validation.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Creates the first ADMIN account from CARPOOL_ADMIN_PHONE / CARPOOL_ADMIN_PASSWORD, but only while
 * no admin exists. Nothing is hardcoded; with the variables unset, nothing happens.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final PasswordEncoder encoder;
    private final AppProperties props;

    public AdminBootstrap(UserRepository users, UserProfileRepository profiles, PasswordEncoder encoder,
                          AppProperties props) {
        this.users = users;
        this.profiles = profiles;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String rawPhone = props.admin().bootstrapPhone();
        String password = props.admin().bootstrapPassword();
        if (rawPhone == null || rawPhone.isBlank() || password == null || password.isBlank()
                || users.existsByRole(User.Role.ADMIN)) {
            return;
        }
        if (password.length() < 12) {
            log.error("CARPOOL_ADMIN_PASSWORD must be at least 12 characters; admin account not created");
            return;
        }
        String phone = PhoneNumbers.normalize(rawPhone);
        if (users.existsByPhone(phone)) {
            log.error("CARPOOL_ADMIN_PHONE is already used by a normal account; admin account not created");
            return;
        }
        User admin = new User();
        admin.setPhone(phone);
        admin.setRole(User.Role.ADMIN);
        admin.setPasswordHash(encoder.encode(password));
        admin.setPhoneVerifiedAt(Instant.now());
        users.saveAndFlush(admin);
        profiles.save(new UserProfile(admin.getId(), "Administrator"));
        log.info("Created the first admin account ({})", PhoneNumbers.mask(phone));
    }
}

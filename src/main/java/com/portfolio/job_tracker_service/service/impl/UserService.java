package com.portfolio.job_tracker_service.service.impl;

import com.portfolio.job_tracker_service.model.UserDetails;
import com.portfolio.job_tracker_service.repository.UserDetailsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class UserService {

    private static final Logger logger = LoggerFactory.getLogger(UserService.class);
    private final UserDetailsRepository userRepository;

    public UserService(UserDetailsRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * @param emailVerified the token's email_verified claim. Matching an existing account by email is only
     *                      safe when the identity provider has verified that the caller owns the address;
     *                      otherwise anyone could claim another user's data by signing up with their email.
     */
    @Transactional
    public UserDetails findOrCreateUser(UserDetails userDetails, boolean emailVerified) {
        logger.info("Fetching user from database: {}", userDetails.id());

        // 1. Returning user — id is the Keycloak "sub"
        Optional<UserDetails> existing = userRepository.findByUserId(userDetails.id());
        if (existing.isPresent()) return existing.get();

        // 2. Known email under an older id (e.g. a user created while auth ran on Supabase)
        //    logging in through Keycloak for the first time — move their data to the new id
        if (emailVerified && userDetails.email() != null && !userDetails.email().isBlank()) {
            Optional<UserDetails> byEmail = userRepository.findByEmail(userDetails.email());
            if (byEmail.isPresent()) {
                logger.info("Migrating user {} from old UUID {} to Keycloak UUID {}",
                        userDetails.email(), byEmail.get().id(), userDetails.id());
                userRepository.migrateUserId(byEmail.get().id(), userDetails.id());
                clearAllCache();
                return userRepository.findByUserId(userDetails.id()).orElseThrow();
            }
        }

        // 3. Brand new user
        return userRepository.save(userDetails);
    }

    @CacheEvict(value = "users", allEntries = true)
    public void clearAllCache() {
        logger.info("🧹 Clearing all user cache");
    }
}
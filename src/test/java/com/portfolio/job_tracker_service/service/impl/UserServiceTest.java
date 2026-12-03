package com.portfolio.job_tracker_service.service.impl;

import com.portfolio.job_tracker_service.model.UserDetails;
import com.portfolio.job_tracker_service.repository.UserDetailsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserServiceTest {

    private UserDetailsRepository repo;
    private UserService service;

    private final UUID oldId = UUID.randomUUID();
    private final UUID newId = UUID.randomUUID();
    private final UserDetails incoming = new UserDetails(newId, "Ada", "Lovelace", "ada@example.com", "");
    private final UserDetails oldUser = new UserDetails(oldId, "Ada", "Lovelace", "ada@example.com", "");

    @BeforeEach
    void setUp() {
        repo = mock(UserDetailsRepository.class);
        service = new UserService(repo);
    }

    @Test
    void returningUserIsLoadedById() {
        when(repo.findByUserId(newId)).thenReturn(Optional.of(incoming));

        assertThat(service.findOrCreateUser(incoming, true)).isEqualTo(incoming);
        verify(repo, never()).migrateUserId(any(), any());
        verify(repo, never()).save(any());
    }

    @Test
    void verifiedEmailMatchingOldAccountIsMigrated() {
        when(repo.findByUserId(newId)).thenReturn(Optional.empty(), Optional.of(incoming));
        when(repo.findByEmail("ada@example.com")).thenReturn(Optional.of(oldUser));

        assertThat(service.findOrCreateUser(incoming, true).id()).isEqualTo(newId);
        verify(repo).migrateUserId(oldId, newId);
        verify(repo, never()).save(any());
    }

    @Test
    void unverifiedEmailIsNeverLinkedToAnExistingAccount() {
        when(repo.findByUserId(newId)).thenReturn(Optional.empty());
        when(repo.findByEmail("ada@example.com")).thenReturn(Optional.of(oldUser));
        when(repo.save(incoming)).thenReturn(incoming);

        service.findOrCreateUser(incoming, false);

        verify(repo, never()).migrateUserId(any(), any());
        verify(repo).save(incoming);
    }

    @Test
    void newUserIsCreated() {
        when(repo.findByUserId(newId)).thenReturn(Optional.empty());
        when(repo.findByEmail(any())).thenReturn(Optional.empty());
        when(repo.save(incoming)).thenReturn(incoming);

        assertThat(service.findOrCreateUser(incoming, true)).isEqualTo(incoming);
        verify(repo, never()).migrateUserId(any(), any());
    }
}

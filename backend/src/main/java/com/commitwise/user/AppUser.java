package com.commitwise.user;

/**
 * Application user. Storage is a plain array inside AppUserFileStore;
 * identity is an id assigned by the store when the record is created.
 */
public class AppUser {

    private Long id;
    private final String email;
    private final String displayName;

    public AppUser(String email, String displayName) {
        if (email == null || email.isBlank()) {
            throw new InvalidUserException("email must not be blank");
        }
        this.email = email;
        this.displayName = displayName == null ? "" : displayName;
    }

    public Long getId() {
        return id;
    }

    public void assignId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }
}

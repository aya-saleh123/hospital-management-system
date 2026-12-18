package backend.services;

import backend.hospital.*;
import exceptions.*;

public class Access {

    private User user;

    public User getUser() { return user; }

    void setUser(User user) { this.user = user; }

    public void requireLogin() {
        if (user == null) {
            throw new AccessDeniedException("Please log in first ");
        }
    }

    public void requireRole(Role... allowed) {
        requireLogin();
        for (Role role : allowed) {
            if (user.getRole() == role) return;
        }
        throw new AccessDeniedException("You are not allowed to do this operation ");
    }
}

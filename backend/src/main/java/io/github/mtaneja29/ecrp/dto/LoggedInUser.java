package io.github.mtaneja29.ecrp.dto;

import io.github.mtaneja29.ecrp.entity.Role;

/** Who is logged in, and what they may do. */
public record LoggedInUser(String username, Role role) {
}

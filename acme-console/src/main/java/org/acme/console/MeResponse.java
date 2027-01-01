package org.acme.console;

import java.util.List;

/**
 * Who is signed in.
 *
 * @param name the user name, empty when security is off
 * @param roles the roles of the user, empty when security is off
 */
public record MeResponse(String name, List<String> roles) {
}

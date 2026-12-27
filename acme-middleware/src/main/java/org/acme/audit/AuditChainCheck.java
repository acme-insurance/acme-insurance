package org.acme.audit;

import java.util.List;
import java.util.Optional;

/**
 * The result of checking the hash chain of one subject.
 *
 * @param fault the first entry that does not match its hash or the hash before it, empty when the chain is intact
 * @param unchecked the entries that have no hash and come before the chain starts, in order
 */
public record AuditChainCheck(Optional<AuditEntry> fault, List<AuditEntry> unchecked) {
}

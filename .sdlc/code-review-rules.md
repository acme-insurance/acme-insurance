# Code review rules

Checklist applied when reviewing a change. The project rules in [AGENTS.md](../AGENTS.md) take precedence.

## General Java

### Exception Handling
- No empty catch blocks — at minimum log the exception
- Checked exceptions used for recoverable conditions, unchecked for programming errors
- Exceptions not used for control flow
- Resources closed in finally blocks or via try-with-resources
- Exception messages are informative (include relevant context)
- No `catch (Exception e)` or `catch (Throwable t)` unless justified
- Custom exceptions extend the appropriate base class

### Immutability
- Fields are `final` where they don't need to change
- Collections returned from methods are unmodifiable when they shouldn't be mutated
- Value objects are immutable

### Null Safety
- `Optional` used for return types that may have no value (not for parameters or fields)
- Null checks at API boundaries
- `Objects.requireNonNull()` for constructor/method parameters that must not be null
- No returning null from methods that return collections (return empty collection instead)

### Generics and Type Safety
- Raw types not used
- Wildcards used appropriately (`? extends` for producers, `? super` for consumers — PECS)
- Unchecked casts avoided or justified with `@SuppressWarnings("unchecked")` and a comment

### Memory and Resources
- Streams closed after use (try-with-resources)
- Large collections not held unnecessarily (clear when done)
- No obvious memory leaks (listeners/callbacks not unregistered, caches unbounded)
- Appropriate initial sizing for collections when size is known

### Naming
- Classes: PascalCase, nouns (`UserService`, `ConfigMapper`)
- Methods: camelCase, verb-first (`getUserById`, `processRequest`)
- Constants: UPPER_SNAKE_CASE
- Packages: lowercase, reverse domain
- No single-letter variables outside loop counters
- Boolean methods/fields: `is/has/can/should` prefix

---

## Quarkus-Specific

### CDI and Beans
- Correct scope annotations: `@ApplicationScoped`, `@RequestScoped`, `@Singleton`
- `@ApplicationScoped` preferred over `@Singleton` (supports interception)
- Constructor injection whenever possible: no `@Inject` fields or setters in production code (test classes are exempt, see `AGENTS.md`)
- No `new` for CDI-managed beans
- `@Produces` methods documented and properly scoped
- `@Observes` used for event handling
- ArC restrictions respected (no `@ConversationScoped`, limited proxy support)

### Configuration
- `@ConfigProperty` or `@ConfigMapping` for configuration values
- Default values provided where sensible
- Configuration documented in `application.properties` or referenced docs
- No hardcoded environment-specific values (URLs, ports, credentials)
- Config property names follow `quarkus.*` or, for application settings, `acme.*`

### Build-Time Philosophy
- Build-time processing preferred over runtime reflection
- `@RegisterForReflection` used only when necessary
- No runtime classpath scanning

### REST Endpoints (RESTEasy Reactive)
- Proper HTTP method annotations (`@GET`, `@POST`, etc.)
- `@Path` annotations follow REST conventions
- Request/response DTOs used (not entity objects directly)
- Proper status codes returned
- Input validation present (`@Valid`, `@NotNull`, etc.)
- Blocking endpoints run on virtual threads (`@RunOnVirtualThread`), not `@Blocking` worker threads

### Persistence (Hibernate ORM / Panache)
- Entity relationships mapped correctly
- Lazy loading used by default, eager only when justified
- Named queries or Panache patterns used (no string concatenation for queries)
- Transaction boundaries clear (`@Transactional` where needed)
- N+1 query prevention (fetch joins, entity graphs)

---

## SmallRye-Specific

### SmallRye Config
- Config sources properly prioritized
- Custom converters registered correctly
- Profile-aware configuration used where appropriate
- Secret handling through config sources (not hardcoded)

### SmallRye Reactive Messaging
- `@Incoming` / `@Outgoing` channel names consistent
- Acknowledgment strategy chosen explicitly
- Error handling strategy defined (dead letter, retry, etc.)
- Connector configuration complete and documented

### SmallRye Health / Metrics / OpenAPI
- Health checks cover meaningful conditions (not just "up")
- Metrics named following conventions
- OpenAPI annotations accurate and complete

---

## Threading and Concurrency

### Thread Safety
- Mutable shared state protected by synchronization or concurrent data structures
- `volatile` used for visibility of simple flags
- `AtomicReference`/`AtomicInteger` used for lock-free updates
- No `synchronized` on `this` or class literals (use private lock objects)
- Double-checked locking uses `volatile`
- Immutable objects preferred for shared state

### Race Conditions — Check For
- Check-then-act sequences (TOCTOU)
- Compound operations on shared state (read-modify-write)
- Lazy initialization without synchronization
- Iterator invalidation during concurrent modification
- Publishing mutable objects before construction completes

### Deadlocks — Check For
- Consistent lock ordering
- No holding locks while calling external code
- Timeouts on lock acquisition where appropriate
- No nested synchronized blocks with different monitors

### Executor / Thread Pool Usage
- Thread pools properly sized
- Tasks don't block thread pool threads unnecessarily
- Executors shut down properly on application stop
- `CompletableFuture` uses explicit executor (not `ForkJoinPool.commonPool()`)

---

## Security Checklist

### Input Validation
- All external input validated (HTTP params, headers, body, file uploads)
- Validation at system boundaries, not deep in business logic
- Allowlists preferred over denylists
- Size limits on all inputs (strings, files, collections)

### Injection Prevention
- SQL: parameterized queries or JPA/Panache (never string concatenation)
- Command injection: avoid `Runtime.exec()`, use ProcessBuilder with explicit args
- LDAP injection: escape special characters
- XPath injection: use parameterized XPath
- Log injection: sanitize user input in log messages

### Data Protection
- Sensitive data not logged (passwords, tokens, PII)
- Secrets from environment variables or secret management (not config files)
- HTTPS enforced for sensitive endpoints
- Proper CORS configuration

---

## Performance Checklist

### Algorithm Complexity
- No O(n^2) or worse in paths that process unbounded input
- Appropriate data structures (HashMap for lookup, TreeMap for sorted)
- String concatenation in loops uses `StringBuilder`

### Database
- Queries use indexes (check new queries against schema)
- N+1 detection: watch for loops that trigger lazy loading
- Batch operations for bulk inserts/updates
- Connection pool properly configured
- Pagination for large result sets

### I/O
- Streams used for large data (not loading all into memory)
- Async I/O where appropriate
- Connection timeouts configured
- Response compression enabled where beneficial

### Caching
- Cacheable data identified
- Cache invalidation strategy clear
- Cache size bounded
- Cache keys chosen correctly (not too broad, not too narrow)

---

## Error Handling

### Graceful Degradation
- Network failures handled (timeouts, connection refused, DNS)
- File system errors handled (not found, permission denied, disk full)
- Database errors handled (connection lost, constraint violation)
- External API errors handled (HTTP errors, malformed responses, timeouts)
- Circuit breaker pattern for external dependencies (SmallRye Fault Tolerance)

### Error Reporting
- Errors logged with sufficient context to diagnose
- Error messages don't leak internal details to users
- Stack traces logged at appropriate level (not in production user-facing responses)
- Correlation IDs for tracing errors across services

---

## Testing Checklist

### Test Quality
- Tests verify behavior, not implementation details
- Test names describe the scenario and expected outcome
- Each test tests one thing
- No test interdependencies
- Assertions are specific (not just `assertNotNull`)

### Coverage
- Happy path covered
- Error cases covered
- Edge cases: null, empty, boundary values, max/min
- Concurrent scenarios tested (if applicable)
- Integration points tested

### Quarkus Test Patterns
- `@QuarkusTest` for CDI + HTTP tests
- Dev Services used for database/messaging tests
- `@TestProfile` for different configurations

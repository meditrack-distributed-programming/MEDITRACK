/**
 * Shared resilience settings (circuit breaker values and registry). It sits outside {@code adapters}
 * because several adapters use it and adapters must not depend on each other; the core (domain,
 * application, ports) never uses it.
 */
package ec.edu.uce.meditrack.identity.resilience;

package in.dishdash.common.events;

import java.util.Map;

/** Something that happened. {@code type} is namespaced and past tense: {@code identity.user.registered}. */
public record DomainEvent(String type, String aggregateType, String aggregateId, Map<String, Object> payload) {}

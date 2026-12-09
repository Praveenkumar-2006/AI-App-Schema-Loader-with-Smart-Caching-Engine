package com.schema.loader.event;

import java.util.Set;
import java.util.UUID;

public record PagesChangedEvent(Set<UUID> ids) {
}

package com.preber.erpcommon.inbox;

import java.io.Serializable;
import java.util.UUID;

public record InboxEventId(String consumerName, UUID eventId) implements Serializable {
}

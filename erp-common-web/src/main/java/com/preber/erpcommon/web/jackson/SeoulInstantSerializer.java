package com.preber.erpcommon.web.jackson;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Instant를 Asia/Seoul의 해당 시점 오프셋을 붙인 현지 시각 문자열로 내보낸다.
 * 과거 시각의 오프셋에는 초가 포함될 수 있다.
 * Jackson은 Instant를 spring.jackson.time-zone과 상관없이 항상 Z로 쓰므로 직렬화기를 따로 둔다.
 */
public class SeoulInstantSerializer extends StdSerializer<Instant> {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    public SeoulInstantSerializer() {
        super(Instant.class);
    }

    @Override
    public void serialize(Instant value, JsonGenerator generator, SerializationContext context)
            throws JacksonException {
        generator.writeString(FORMATTER.format(value.atZone(SEOUL)));
    }
}

package com.preber.erpcommon.web.jackson;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Instant를 서울 시간대 오프셋(+09:00)을 붙인 RFC 3339 문자열로 내보낸다.
 * 예: 2026-12-09T23:00:00Z → "2026-12-10T08:00:00+09:00". 같은 순간이며 표기만 서울 기준이다.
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

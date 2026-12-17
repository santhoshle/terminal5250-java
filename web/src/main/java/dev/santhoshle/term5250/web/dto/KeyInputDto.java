package dev.santhoshle.term5250.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Inbound browser-to-server WebSocket payload. A single flexible shape covers all
 * {@code type} discriminator values (CONNECT, DISCONNECT, AID, CHAR); fields irrelevant to a
 * given type are simply null. {@code character} is bound from the JSON key {@code "char"}
 * since {@code char} is a reserved word and cannot be a record component name.
 */
public record KeyInputDto(
    String type,
    String systemId,
    String key,
    @JsonProperty("char") String character,
    Integer fieldIndex,
    String value,
    Integer row,
    Integer col
) {
}

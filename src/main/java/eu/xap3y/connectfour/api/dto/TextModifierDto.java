package eu.xap3y.connectfour.api.dto;

import lombok.Value;
import lombok.experimental.Accessors;

@Value
@Accessors(fluent = true)
public class TextModifierDto {
    boolean withPrefix;
    boolean colored;
}

package com.lottery.interfaces.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Draw in whichever activity the rule tree picks for the user's profile (for example age and gender).
 */
public record QuantifiedDrawRequest(
        @NotNull @Positive Long treeId,
        @NotNull @Size(max = 20) Map<String, String> attributes) {
}

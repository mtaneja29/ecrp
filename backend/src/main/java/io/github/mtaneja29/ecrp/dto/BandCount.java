package io.github.mtaneja29.ecrp.dto;

/** How many customers are in a risk band, and how many of them no agent has dealt with yet. */
public record BandCount(long total, long pending) {
}

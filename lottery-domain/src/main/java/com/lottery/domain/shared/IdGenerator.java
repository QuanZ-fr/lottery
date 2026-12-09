package com.lottery.domain.shared;

/** Source of unique ids for participations and orders. */
@FunctionalInterface
public interface IdGenerator {

    long nextId();
}

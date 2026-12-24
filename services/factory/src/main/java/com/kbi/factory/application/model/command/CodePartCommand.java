package com.kbi.factory.application.model.command;

/**
 * One part of a change that is too large for one request (PRD-008 FR-003). The parts in order are
 * one JSON document with the files, deletions and libraries of the change.
 *
 * @param number from 1
 * @param total how many parts the document has
 * @param digest SHA-256 of the whole document in UTF-8, in hexadecimal
 * @param data this part of the document
 */
public record CodePartCommand(int number, int total, String digest, String data) {}

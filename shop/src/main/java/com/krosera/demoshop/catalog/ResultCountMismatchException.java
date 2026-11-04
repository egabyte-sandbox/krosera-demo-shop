package com.krosera.demoshop.catalog;

public class ResultCountMismatchException extends RuntimeException {

    public ResultCountMismatchException(int page, int expected, int actual) {
        super("Page " + page + " returned " + actual + " products, expected " + expected);
    }
}

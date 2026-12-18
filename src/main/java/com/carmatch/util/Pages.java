package com.carmatch.util;

import com.carmatch.exception.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class Pages {

    private static final int MAX_SIZE = 100;

    private Pages() {}

    /** PageRequest.of, but wrong values are a 400 and one request cannot load a whole table. */
    public static Pageable of(int page, int size, Sort sort) {
        if (size < 1 || size > MAX_SIZE) {
            throw new BadRequestException("size must be between 1 and " + MAX_SIZE);
        }
        // Hibernate needs the row offset to fit in an int
        if (page < 0 || (page + 1L) * size > Integer.MAX_VALUE) {
            throw new BadRequestException("page is out of range");
        }
        return PageRequest.of(page, size, sort);
    }
}

package vn.tsolve.review.service;

import vn.tsolve.review.dto.NeedsUpdateDefaultValues;

/** Reads the validated environment defaults of the Needs update signals; one source for every module. */
public interface NeedsUpdateDefaultsReader {
    NeedsUpdateDefaultValues defaults();
}

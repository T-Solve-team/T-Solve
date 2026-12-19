package vn.tsolve.review.service.impl;

import org.springframework.stereotype.Service;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;
import vn.tsolve.review.service.NeedsUpdateDefaultsReader;

@Service
public class NeedsUpdateDefaultsReaderImpl implements NeedsUpdateDefaultsReader {
    private final NeedsUpdateDefaults defaults;

    public NeedsUpdateDefaultsReaderImpl(NeedsUpdateDefaults defaults) {
        this.defaults = defaults;
    }

    @Override
    public NeedsUpdateDefaultValues defaults() {
        return new NeedsUpdateDefaultValues(
                defaults.helpfulRate(), defaults.minRatings(), defaults.wrongMarks(), defaults.wrongDays());
    }
}

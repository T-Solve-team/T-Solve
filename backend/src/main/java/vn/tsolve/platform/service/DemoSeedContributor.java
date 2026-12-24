package vn.tsolve.platform.service;

import vn.tsolve.platform.dto.SeedWorkspace;

public interface DemoSeedContributor {
    int order();

    void seed(SeedWorkspace workspace);
}

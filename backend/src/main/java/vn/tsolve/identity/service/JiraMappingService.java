package vn.tsolve.identity.service;

import vn.tsolve.identity.dto.JiraMappingOptionsResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.ReplaceJiraMappingRequest;

public interface JiraMappingService {
    JiraMappingResponse getMapping();

    JiraMappingOptionsResponse getOptions();

    JiraMappingResponse replaceMapping(ReplaceJiraMappingRequest request);

    JiraMappingResponse getEffectiveMapping();
}

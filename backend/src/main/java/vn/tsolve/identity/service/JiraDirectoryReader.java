package vn.tsolve.identity.service;

import java.util.List;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;

public interface JiraDirectoryReader {
    Options readOptions();

    record Options(List<Option> projectRoles, List<Option> groups, List<Option> categories) {}
}

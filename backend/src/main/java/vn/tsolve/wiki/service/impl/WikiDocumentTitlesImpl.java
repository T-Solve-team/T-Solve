package vn.tsolve.wiki.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.service.WikiDocumentTitles;

@Service
@Transactional(readOnly = true)
public class WikiDocumentTitlesImpl implements WikiDocumentTitles {

    private final AccessRepository repository;

    public WikiDocumentTitlesImpl(AccessRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<String> viewableTitle(UUID accountId, UUID documentId) {
        if (accountId == null || documentId == null) {
            return Optional.empty();
        }
        return repository.findViewableTitle(accountId, documentId);
    }
}

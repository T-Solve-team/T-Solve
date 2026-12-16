package vn.tsolve.wiki;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import vn.tsolve.triage.service.WikiDocumentAccess;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.service.WikiDocumentTitles;
import vn.tsolve.wiki.service.impl.WikiDocumentAccessImpl;
import vn.tsolve.wiki.service.impl.WikiDocumentTitlesImpl;

class WikiDocumentTitlesIT extends WikiReadTestSupport {

    private static AnnotationConfigApplicationContext context;
    private WikiDocumentTitles titles;
    private WikiDocumentAccess documents;
    private long otherDepartment;
    private long otherSpace;

    @BeforeAll
    static void startServices() {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> jdbc.getDataSource());
        context.register(Config.class);
        context.refresh();
    }

    @AfterAll
    static void closeServices() {
        if (context != null) {
            context.close();
        }
    }

    @BeforeEach
    void prepareServices() {
        titles = context.getBean(WikiDocumentTitles.class);
        documents = context.getBean(WikiDocumentAccess.class);
        otherDepartment = department("Finance");
        otherSpace = space(otherDepartment, "Finance Wiki");
    }

    @Test
    void returnsTitleOfAViewableDocument_AC_001_13() {
        UUID companyWide = document(otherSpace, null, "VPN Setup Guide", "COMPANY_WIDE", "PENDING", "Guide body");
        UUID ownSpaceDoc = document(space, null, "Support Escalation Playbook", "DEPARTMENT", "INDEXED", "Body");
        UUID grantedDoc = document(otherSpace, null, "Finance Runbook", "DEPARTMENT", "FAILED", "Runbook body");
        jdbc.update(
                "INSERT INTO space_permission(space_id, user_id, granted_by, granted_at) VALUES (?, ?, ?, now())",
                otherSpace,
                user,
                user);

        assertViewable(user, companyWide, "VPN Setup Guide");
        assertViewable(user, ownSpaceDoc, "Support Escalation Playbook");
        assertViewable(user, grantedDoc, "Finance Runbook");
    }

    @Test
    void answersEmptyForADocumentTheAccountCannotView_AC_001_13() {
        UUID restricted = document(otherSpace, null, "Finance Private Policy", "DEPARTMENT", "INDEXED", "Body");
        UUID companyWide = document(space, null, "Company Handbook", "COMPANY_WIDE", "INDEXED", "Handbook body");
        UUID ownSpaceDoc = document(space, null, "Support Internal", "DEPARTMENT", "INDEXED", "Internal body");

        assertNotViewable(user, restricted);
        assertNotViewable(UUID.randomUUID(), companyWide);
        assertViewable(user, companyWide, "Company Handbook");
        assertViewable(user, ownSpaceDoc, "Support Internal");

        jdbc.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", user);

        assertNotViewable(user, companyWide);
        assertNotViewable(user, ownSpaceDoc);
    }

    @Test
    void answersEmptyForTrashedOrUnknownDocuments_AC_001_13() {
        // STORY-009 (not_at_source / AC-009.9) is not in the schema yet; findViewableTitle reuses
        // AccessSql.VIEWABLE_DOCUMENT so it will inherit that predicate when STORY-009 lands.
        UUID trashed = document(space, null, "Trashed Guide", "COMPANY_WIDE", "INDEXED", "Body");
        jdbc.update(
                "UPDATE wiki_document SET status = 'DELETED', deleted_by = ?, deleted_at = now()"
                        + " WHERE wiki_document_id = ?",
                user,
                trashed);
        UUID purged = document(space, null, "Purged Guide", "COMPANY_WIDE", "INDEXED", "Body");
        jdbc.update("DELETE FROM wiki_document WHERE wiki_document_id = ?", purged);
        long hiddenSpace = space(department("Ops"), "Ops Wiki");
        UUID inHiddenSpace = document(hiddenSpace, null, "Hidden Space Guide", "COMPANY_WIDE", "INDEXED", "Body");
        jdbc.update("UPDATE space SET status = 'HIDDEN' WHERE space_id = ?", hiddenSpace);
        long deletedDepartment = department("Legacy");
        long deletedDepartmentSpace = space(deletedDepartment, "Legacy Wiki");
        UUID inDeletedDepartment =
                document(deletedDepartmentSpace, null, "Legacy Guide", "COMPANY_WIDE", "INDEXED", "Body");
        jdbc.update("UPDATE department SET status = 'DELETED' WHERE department_id = ?", deletedDepartment);

        assertNotViewable(user, trashed);
        assertNotViewable(user, purged);
        assertNotViewable(user, UUID.randomUUID());
        assertNotViewable(user, inHiddenSpace);
        assertNotViewable(user, inDeletedDepartment);
    }

    private void assertViewable(UUID accountId, UUID documentId, String expectedTitle) {
        assertThat(documents.available(accountId.toString(), List.of(documentId.toString())))
                .containsExactly(documentId.toString());
        assertThat(titles.viewableTitle(accountId, documentId)).contains(expectedTitle);
    }

    private void assertNotViewable(UUID accountId, UUID documentId) {
        assertThat(documents.available(accountId.toString(), List.of(documentId.toString())))
                .isEmpty();
        assertThat(titles.viewableTitle(accountId, documentId)).isEmpty();
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = AccessRepository.class)
    static class Config {
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan("vn.tsolve.wiki.entity");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        WikiDocumentTitles wikiDocumentTitles(AccessRepository accessRepository) {
            return new WikiDocumentTitlesImpl(accessRepository);
        }

        @Bean
        WikiDocumentAccess wikiDocumentAccess(AccessRepository accessRepository) {
            return new WikiDocumentAccessImpl(accessRepository);
        }
    }
}

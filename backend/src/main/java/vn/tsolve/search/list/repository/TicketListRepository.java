package vn.tsolve.search.list.repository;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.search.scope.entity.SearchTicket;

public interface TicketListRepository
        extends JpaRepository<SearchTicket, UUID>, JpaSpecificationExecutor<SearchTicket> {
    @Query("select distinct t.departmentId from SearchTicket t where t.departmentPublicId = :publicId")
    Optional<Long> findDepartmentId(@Param("publicId") UUID publicId);

    List<FilterOption> findFilterOptions(Specification<SearchTicket> specification);

    record FilterOption(UUID projectId, String projectName, UUID departmentId, String departmentName) {}
}

class TicketListRepositoryImpl {
    private final EntityManager entityManager;

    TicketListRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public List<TicketListRepository.FilterOption> findFilterOptions(Specification<SearchTicket> specification) {
        var builder = entityManager.getCriteriaBuilder();
        var query = builder.createQuery(TicketListRepository.FilterOption.class);
        var ticket = query.from(SearchTicket.class);
        query.select(builder.construct(
                        TicketListRepository.FilterOption.class,
                        ticket.get("projectPublicId"),
                        ticket.get("projectName"),
                        ticket.get("departmentPublicId"),
                        ticket.get("departmentName")))
                .distinct(true)
                .where(specification.toPredicate(ticket, query, builder));
        return entityManager.createQuery(query).getResultList();
    }
}

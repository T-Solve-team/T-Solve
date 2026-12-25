package vn.tsolve.workspace.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.platform.dto.SeedWorkspace;
import vn.tsolve.platform.service.DemoSeedContributor;

/** Demo Departments, each with its Space (platform AC-012.7, KAN-46). Runs first: the other contributors name them. */
@Component
@Profile("seed")
public class DepartmentDemoSeed implements DemoSeedContributor {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public DepartmentDemoSeed(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    record Data(List<String> departments) {}

    @Override
    public int order() {
        return 10;
    }

    @Override
    @Transactional
    public void seed(SeedWorkspace workspace) {
        for (String name : json.convertValue(workspace.data(), Data.class).departments()) {
            jdbc.sql("INSERT INTO department (name) VALUES (:name) ON CONFLICT DO NOTHING")
                    .param("name", name)
                    .update();
            jdbc.sql("""
                INSERT INTO space (department_id, name) SELECT department_id, name FROM department WHERE name = :name
                ON CONFLICT (department_id) DO NOTHING
                """).param("name", name).update();
        }
    }
}

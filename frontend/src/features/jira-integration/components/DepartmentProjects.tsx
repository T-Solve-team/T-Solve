import { Button, Flex, Input } from 'antd';
import { useState } from 'react';
import type { ProjectRow } from '@/shared/api';
import { AppForm, EmptyState, ErrorState, FormField, LoadingState } from '@/shared/ui';
import { useProjects } from '../hooks/useProjects';
import { AddProjectModal } from './AddProjectModal';
import { ProjectsTable } from './ProjectsTable';

/** Retired 3.1 view (removed in Task 26); kept compiling while MyProjectsTable serves screen 3.1. */
export function DepartmentProjects() {
  const projects = useProjects();
  const [isAddOpen, setAddOpen] = useState(false);
  if (projects.isPending) return <LoadingState />;
  if (projects.isError) {
    return <ErrorState error={projects.error} onRetry={() => void projects.refetch()} />;
  }
  const rows: ProjectRow[] = projects.data.map((p) => ({
    projectId: p.projectId,
    jiraProjectKey: p.jiraProjectKey,
    projectManager: p.projectManagers[0] ? { userId: '', fullName: p.projectManagers[0] } : null,
    memberCount: p.resolverCount,
    status: p.status,
  }));
  const departmentName = projects.data[0]?.departmentName ?? '';
  return (
    <>
      <AppForm>
        <FormField label="Department" htmlFor="department">
          <Input id="department" value={departmentName} readOnly />
        </FormField>
      </AppForm>
      <Flex justify="end">
        <Button type="primary" onClick={() => setAddOpen(true)}>
          Add project
        </Button>
      </Flex>
      {rows.length === 0 ? <EmptyState /> : <ProjectsTable rows={rows} />}
      <AddProjectModal isOpen={isAddOpen} onClose={() => setAddOpen(false)} />
    </>
  );
}

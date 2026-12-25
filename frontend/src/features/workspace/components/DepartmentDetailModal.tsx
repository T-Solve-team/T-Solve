import { Button, Descriptions, Form, Input, Select } from 'antd';
import { useCallback, useRef, useState } from 'react';
import {
  useGetDepartment,
  type DepartmentDetail,
  type UpdateDepartmentRequest,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import {
  AppForm,
  ConfirmDialog,
  DetailModal,
  ErrorState,
  FormField,
  LoadingState,
} from '@/shared/ui';
import { useRemoveDepartment, useSaveDepartment } from '../hooks/useDepartmentMutations';

/** "None" is `''` inside the form only; the request sends null (K121, decided in planning). */
type DepartmentFormValues = Pick<UpdateDepartmentRequest, 'name'> & { defaultProjectId: string };

type DepartmentDetailModalProps = { departmentId: string; onClose: () => void };

/**
 * 2.3 Department Detail (popup on 2.2) — UC-13, workspace STORY-004 and STORY-013 (KAN-493). It opens with the name
 * and the default Project, Close, Delete and Edit; Edit turns it into the form with Cancel and Save. Delete asks
 * first (UC-14, STORY-020).
 */
export function DepartmentDetailModal({ departmentId, onClose }: DepartmentDetailModalProps) {
  const department = useGetDepartment(departmentId);
  const [form] = Form.useForm<DepartmentFormValues>();
  const [isEditing, setIsEditing] = useState(false);
  const [isConfirmingDelete, setIsConfirmingDelete] = useState(false);
  const save = useSaveDepartment();
  const remove = useRemoveDepartment();
  const isSubmitting = useRef(false);
  // After Save or Cancel, Edit gets the focus as soon as it is in the page (AC-004.9, AC-004.12).
  const shouldFocusEdit = useRef(false);
  const editButtonRef = useCallback((button: HTMLButtonElement | null) => {
    if (button && shouldFocusEdit.current) button.focus();
  }, []);

  function startEdit() {
    shouldFocusEdit.current = false;
    setIsEditing(true);
  }

  function closeForm() {
    shouldFocusEdit.current = true;
    setIsEditing(false);
  }

  // AC-004.13, AC-020.8: no way of closing the popup works while a save or a delete runs.
  function handleClose() {
    if (!isSubmitting.current && !remove.isPending) onClose();
  }

  function handleDelete() {
    if (remove.isPending) return;
    remove.mutate(
      { departmentId },
      { onSuccess: onClose, onError: () => setIsConfirmingDelete(false) },
    );
  }

  function handleSubmit(values: DepartmentFormValues) {
    if (isSubmitting.current) return;
    isSubmitting.current = true;
    save.mutate(
      {
        departmentId,
        data: { name: values.name.trim(), defaultProjectId: values.defaultProjectId || null },
      },
      {
        onSuccess: closeForm,
        onSettled: () => {
          isSubmitting.current = false;
        },
        onError: (error) => {
          if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  function handleCancel() {
    if (isSubmitting.current) return;
    form.resetFields();
    closeForm();
  }

  const loaded: DepartmentDetail | undefined = department.data;

  let body;
  if (department.isPending) body = <LoadingState />;
  else if (!loaded)
    body = <ErrorState error={department.error} onRetry={() => void department.refetch()} />;
  else if (isEditing)
    body = (
      <AppForm<DepartmentFormValues>
        form={form}
        initialValues={{
          name: loaded.name,
          defaultProjectId: loaded.defaultProject?.projectId ?? '',
        }}
        clearOnDestroy
        onFinish={handleSubmit}
      >
        <FormField<DepartmentFormValues>
          name="name"
          label="Department name"
          rules={[rules.required('Department name'), rules.maxLength('Department name', 50)]}
        >
          <Input autoFocus count={{ show: true, max: 50 }} />
        </FormField>
        <FormField<DepartmentFormValues>
          name="defaultProjectId"
          label="Default Project"
          extra="Leave it as None for a Department that does not handle support requests. Issues from the Knowledge Chatbot are created in this Project with the type Task."
        >
          <Select
            virtual={false}
            disabled={save.isPending}
            options={[
              { value: '', label: 'None' },
              ...loaded.projects.map((p) => ({ value: p.projectId, label: p.jiraProjectKey })),
            ]}
          />
        </FormField>
      </AppForm>
    );
  else
    body = (
      <Descriptions
        column={1}
        items={[
          { key: 'name', label: 'Name', children: loaded.name },
          {
            key: 'defaultProject',
            label: 'Default Project',
            children: loaded.defaultProject?.jiraProjectKey ?? 'None',
          },
        ]}
      />
    );

  let footer;
  if (isEditing)
    footer = [
      <Button key="cancel" onClick={handleCancel}>
        Cancel
      </Button>,
      <Button
        key="save"
        type="primary"
        loading={save.isPending}
        disabled={save.isPending}
        onClick={() => form.submit()}
      >
        Save
      </Button>,
    ];
  else
    footer = [
      <Button key="close" onClick={handleClose}>
        Close
      </Button>,
      loaded && (
        <Button key="delete" danger onClick={() => setIsConfirmingDelete(true)}>
          Delete
        </Button>
      ),
      loaded && (
        <Button key="edit" type="primary" ref={editButtonRef} onClick={startEdit}>
          Edit
        </Button>
      ),
    ];

  return (
    <>
      <DetailModal isOpen title="Department Detail" onClose={handleClose} footer={footer}>
        {body}
      </DetailModal>
      {loaded && isConfirmingDelete && (
        <ConfirmDialog
          isOpen
          code="MSG45"
          params={{ department_name: loaded.name, count: loaded.projectCount }}
          isDanger
          okText="Delete"
          isConfirming={remove.isPending}
          onConfirm={handleDelete}
          onCancel={() => {
            if (!remove.isPending) setIsConfirmingDelete(false);
          }}
        />
      )}
    </>
  );
}

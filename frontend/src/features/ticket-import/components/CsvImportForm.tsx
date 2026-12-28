import { useMutation } from '@tanstack/react-query';
import { Alert, Button, Flex, Form, Radio, Select } from 'antd';
import { useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  downloadCsvTemplate,
  useUploadCsvImport,
  type ApiError,
  type ImportType,
  type UploadCsvImportBody,
} from '@/shared/api';
import { rules } from '@/shared/forms';
import { MESSAGES, msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { AppForm, CsvUpload, FormField } from '@/shared/ui';
import { onlyProjectId, useManagedProjectOptions } from '../hooks/useManagedProjects';
import { saveTextFile } from '../lib/save-text-file';
import styles from './CsvImportForm.module.css';

const TEMPLATE_FILE_NAME = 'ticket-import-template.csv';

const IMPORT_TYPES: { value: ImportType; label: string }[] = [
  { value: 'WITH_SOLUTION', label: 'Tickets with a Solution' },
  { value: 'WITHOUT_SOLUTION', label: 'Tickets without a Solution' },
];

/**
 * CSV tab of 5.1 Import Tickets — SRS III.5.1, UC-21 steps 2–4: Project *, Import type, Download template,
 * CSV file *, Upload. The template and the upload follow the chosen Import type (AC-015.1).
 * Success opens the Import Preview; a rejected file keeps the chosen Project and file (AC-008.7).
 */
export function CsvImportForm() {
  const [form] = Form.useForm<UploadCsvImportBody>();
  const importType = Form.useWatch('importType', form);
  const file = Form.useWatch('file', form);
  const navigate = useNavigate();
  // Show the upload error only while the rejected file is still selected (BUG-600).
  const [rejection, setRejection] = useState<{
    error: ApiError;
    file: UploadCsvImportBody['file'];
  } | null>(null);
  const projects = useManagedProjectOptions();

  // Errors: the global toast.
  const template = useMutation({
    mutationFn: (importType: ImportType) =>
      downloadCsvTemplate({ importType }, { headers: { Accept: 'text/csv' } }),
    onSuccess: (text) => saveTextFile(text, TEMPLATE_FILE_NAME),
  });

  const upload = useUploadCsvImport({ mutation: { meta: { handlesOwnErrors: true } } });
  // A double click passes the async validation twice before `isPending` renders: one upload only (AC-008.8).
  const isSending = useRef(false);

  function handleFinish(values: UploadCsvImportBody) {
    if (isSending.current) return;
    isSending.current = true;
    setRejection(null);
    upload.mutate(
      { data: values },
      {
        onSettled: () => {
          isSending.current = false;
        },
        onSuccess: (preview) =>
          void navigate(`${paths.importPreview}?previewId=${preview.previewId}`),
        onError: (error) => {
          // The global MSG07 dialog is the one message for a 401 (guideline 06 §6).
          if (error.status === 401) return;
          if (MESSAGES[error.code].type === 'field') {
            form.setFields([{ name: 'file', errors: [msg(error.code, error.params)] }]);
          } else {
            setRejection({ error, file: values.file });
          }
        },
      },
    );
  }

  return (
    <Flex vertical gap="middle">
      {rejection && rejection.file === file && (
        <Alert type="error" showIcon title={msg(rejection.error.code, rejection.error.params)} />
      )}
      <AppForm<UploadCsvImportBody> form={form} onFinish={handleFinish}>
        <FormField<UploadCsvImportBody>
          name="projectId"
          label="Project"
          initialValue={onlyProjectId(projects)}
          rules={[rules.required('Project')]}
        >
          <Select options={projects} virtual={false} />
        </FormField>
        <FormField<UploadCsvImportBody>
          name="importType"
          label="Import type"
          initialValue="WITH_SOLUTION"
        >
          <Radio.Group aria-label="Import type" options={IMPORT_TYPES} />
        </FormField>
        <Button
          type="link"
          className={styles.template}
          loading={template.isPending}
          onClick={() => template.mutate(importType ?? 'WITH_SOLUTION')}
        >
          Download template
        </Button>
        <CsvUpload name="file" label="CSV file" required />
        <Button type="primary" htmlType="submit" loading={upload.isPending}>
          Upload
        </Button>
      </AppForm>
    </Flex>
  );
}

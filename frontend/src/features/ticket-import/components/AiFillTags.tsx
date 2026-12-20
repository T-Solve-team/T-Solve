import { WarningOutlined } from '@ant-design/icons';
import { Alert, Flex, Typography } from 'antd';
import type {
  AiFinding,
  AiFindingKind,
  AiFindingSection,
  ImportPreviewRowResponse,
} from '@/shared/api';
import { StatusTag } from '@/shared/ui';

const KIND_LABELS: Record<AiFindingKind, string> = {
  PASSWORD: 'password',
  API_KEY_OR_TOKEN: 'API key or token',
  PRIVATE_KEY: 'private key',
  CONNECTION_STRING: 'connection string',
  EMAIL: 'email address',
  PHONE_NUMBER: 'phone number',
  NATIONAL_ID: 'national ID',
  CARD_NUMBER: 'card number',
  INTERNAL_IP: 'internal IP address',
  HOST_NAME: 'host name',
  OTHER: 'sensitive data',
};

/** The section names of the popup's fields. */
const SECTION_LABELS: Record<AiFindingSection, string> = {
  SYMPTOMS: 'Symptoms',
  ROOT_CAUSE: 'Root cause',
  RESOLUTION_STEPS: 'Resolution steps',
  WORKAROUND: 'Workaround',
  SCOPE_OF_APPLICABILITY: 'Scope',
};

type AiFillTagsProps = {
  row: Pick<ImportPreviewRowResponse, 'aiFillStatus' | 'aiDrafted' | 'opened' | 'findingCount'>;
};

/** What AI fill did to a row, in the rows list and in the popup (AC-019.5). */
export function AiFillTags({
  row: { aiFillStatus, aiDrafted, opened, findingCount },
}: AiFillTagsProps) {
  if (!aiFillStatus && !aiDrafted && !findingCount) return null;
  return (
    <Flex gap="small" align="center" wrap>
      {aiFillStatus === 'DRAFTING' && <StatusTag status="AI_DRAFTING" />}
      {aiFillStatus === 'FAILED' && <StatusTag status="AI_DRAFT_FAILED" />}
      {aiDrafted && <StatusTag status="AI_DRAFTED" />}
      {aiDrafted && !opened && <StatusTag status="NOT_OPENED" />}
      {!!findingCount && (
        <Typography.Text type="warning">
          <WarningOutlined aria-label="Possible sensitive data" /> {findingCount}
        </Typography.Text>
      )}
    </Flex>
  );
}

/** The kind AI found has no name of its own, only the label AI gave it. */
function findingText({ kind, label, section, maskedExcerpt }: AiFinding): string {
  const name = (kind === 'OTHER' && label) || KIND_LABELS[kind];
  return `Possible ${name} in ${SECTION_LABELS[section]}: ${maskedExcerpt}`;
}

type AiFindingsProps = {
  row: Pick<ImportPreviewRowResponse, 'aiDrafted' | 'aiChecked' | 'findings'>;
};

/** The possible sensitive data of an AI draft, above its sections (AC-019.6); a warning only. */
export function AiFindings({ row: { aiDrafted, aiChecked, findings = [] } }: AiFindingsProps) {
  const isUnchecked = aiChecked === false;
  if (!aiDrafted || (findings.length === 0 && !isUnchecked)) return null;
  return (
    <Alert
      type="warning"
      showIcon
      title={
        <Flex vertical>
          {findings.map((finding, i) => (
            <span key={i}>{findingText(finding)}</span>
          ))}
          {isUnchecked && (
            <span>AI could not check this text; only the patterns were checked.</span>
          )}
        </Flex>
      }
    />
  );
}

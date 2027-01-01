import type { FormInstance, FormRule } from 'antd';
import type { ApiError, ProjectSettings, ProjectSettingsRequest } from '@/shared/api';
import { msg } from '@/shared/messages';

/** Select value for "Workspace default" (no threshold of the Project's own). */
export const DEFAULT_THRESHOLD = 'DEFAULT';
/** Select value for "None" (no default Resolver). */
export const NO_RESOLVER = 'NONE';

/** AC-018.7: 0.50 to 0.95 in steps of 0.05. */
export const THRESHOLDS = [
  '0.50',
  '0.55',
  '0.60',
  '0.65',
  '0.70',
  '0.75',
  '0.80',
  '0.85',
  '0.90',
  '0.95',
];

export const LABELS = {
  assistEnabled: 'Issue Assist',
  issueTypeIds: 'Issue types',
  confidenceThreshold: 'Confidence threshold',
  autoCloseEnabled: 'Automatic closing',
  reminderHours: 'Reminder after (working hours)',
  closeHours: 'Close after the reminder (working hours)',
  defaultResolverId: 'Default Resolver',
  helpfulRate: 'Helpful rate below',
  minRatings: 'Minimum number of ratings',
  wrongMarks: 'Wrong marks from different Resolvers',
  wrongDays: 'Wrong marks counted within (days)',
  reviewRange: 'Review deadline (working days)',
} as const;

/** The label each API field path shows in a message that names the field (MSG01, MSG_NEW_PI_3). */
const FIELD_LABELS: Record<string, string> = {
  'autoClose.reminderHours': LABELS.reminderHours,
  'autoClose.closeHours': LABELS.closeHours,
  'needsUpdate.helpfulRate': LABELS.helpfulRate,
  'needsUpdate.minRatings': LABELS.minRatings,
  'needsUpdate.wrongMarks': LABELS.wrongMarks,
  'needsUpdate.wrongDays': LABELS.wrongDays,
  reviewRange: LABELS.reviewRange,
  issueTypeIds: LABELS.issueTypeIds,
};

/** The form's own shape: the two "empty" choices of the lists are sentinel strings, the numbers may be cleared. */
export type SettingsFormValues = {
  assistEnabled: boolean;
  confidenceThreshold: string;
  autoClose: { enabled: boolean; reminderHours: number | null; closeHours: number | null };
  defaultResolverId: string;
  needsUpdate: {
    helpfulRate: number | null;
    minRatings: number | null;
    wrongMarks: number | null;
    wrongDays: number | null;
  };
  reviewRange: number | null;
  /** null while the default applies, as stored (AC-024.7). */
  issueTypeIds: string[] | null;
};

/** A stored default Resolver that is not a Resolver of the Project counts as None (AC-020.5). */
export function toFormValues(
  settings: ProjectSettings,
  resolverIds?: ReadonlySet<string>,
): SettingsFormValues {
  const stored = settings.defaultResolverId;
  const known = stored !== null && (resolverIds === undefined || resolverIds.has(stored));
  return {
    assistEnabled: settings.assistEnabled,
    confidenceThreshold:
      settings.confidenceThreshold === null
        ? DEFAULT_THRESHOLD
        : settings.confidenceThreshold.toFixed(2),
    autoClose: { ...settings.autoClose },
    defaultResolverId: known ? stored : NO_RESOLVER,
    needsUpdate: { ...settings.needsUpdate },
    reviewRange: settings.reviewRange,
    issueTypeIds: settings.issueTypeIds,
  };
}

/** The full settings of AC-018.2, or null while a required number is still empty (the form blocks that first). */
export function toRequest(values: SettingsFormValues): ProjectSettingsRequest | null {
  const { reminderHours, closeHours } = values.autoClose;
  if (reminderHours === null || closeHours === null || values.reviewRange === null) return null;
  return {
    assistEnabled: values.assistEnabled,
    confidenceThreshold:
      values.confidenceThreshold === DEFAULT_THRESHOLD ? null : Number(values.confidenceThreshold),
    autoClose: { enabled: values.autoClose.enabled, reminderHours, closeHours },
    defaultResolverId: values.defaultResolverId === NO_RESOLVER ? null : values.defaultResolverId,
    needsUpdate: { ...values.needsUpdate },
    reviewRange: values.reviewRange,
    issueTypeIds: values.issueTypeIds,
  };
}

/** MSG01 for a number the user left empty (AC-018.4 and the two hours of AC-019.2). */
export function requiredNumber(label: string): FormRule {
  // `required`, not a validator: only then does the form show the `*` (BUG-658). `rules.required` is for text.
  return { required: true, message: msg('MSG01', { field_name: label }) };
}

/**
 * Server field errors as antd field entries. The API names a nested field by its JSON path
 * (`autoClose.closeHours`), which is the path of the form field; the message names the field by its label.
 */
export function applyFieldErrors(form: FormInstance, error: ApiError): void {
  form.setFields(
    error.fieldErrors.map((fieldError) => {
      const label = FIELD_LABELS[fieldError.field];
      const params = label ? { ...fieldError.params, field_name: label } : fieldError.params;
      return { name: fieldError.field.split('.'), errors: [msg(fieldError.code, params)] };
    }),
  );
}

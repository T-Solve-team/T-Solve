import { useRef, useState } from 'react';
import {
  Role,
  type ApiError,
  type UpdateUserRolesRequest,
  type UpdateUserStatusRequest,
  type UserDetail,
} from '@/shared/api';
import { useUserHandoverOptions } from './useUserDetail';
import { useChangeUserRoles } from './useUserMutations';

type Handovers = Pick<UpdateUserStatusRequest, 'spaceHandovers'>;

/** Role updates hand over Spaces only: a Project Manager is changed in Jira (AC-007.17). */
export function useRoleUpdateFlow(user: UserDetail, onError: (error: ApiError) => void) {
  const change = useChangeUserRoles();
  const options = useUserHandoverOptions(user.id, false);
  const checking = useRef(false);
  const [step, setStep] = useState<'handover' | 'checking' | 'options-error' | null>(null);
  const [requested, setRequested] = useState<UpdateUserRolesRequest | null>(null);
  const submitting = useRef(false);

  function scope(data: UpdateUserRolesRequest) {
    return {
      projectIds: [],
      spaceIds: user.managedSpaces
        .filter(
          (space) =>
            !data.roles.includes(Role.KNOWLEDGE_MANAGER) || !data.spaceIds.includes(space.spaceId),
        )
        .map((space) => space.spaceId),
    };
  }

  function perform(data: UpdateUserRolesRequest, reportError?: (error: ApiError) => void) {
    if (submitting.current) return;
    submitting.current = true;
    change.mutate(
      { userId: user.id, data },
      {
        onSuccess: () => {
          setStep(null);
          setRequested(null);
        },
        onError: (error) => {
          if (!reportError) setStep(null);
          (reportError ?? onError)(error);
        },
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  async function proceed(data: UpdateUserRolesRequest) {
    if (checking.current || submitting.current) return;
    const removed = scope(data);
    setRequested(data);
    if (!removed.spaceIds.length) {
      perform(data);
      return;
    }
    checking.current = true;
    setStep('checking');
    const result = await options.refetch();
    checking.current = false;
    if (!result.isSuccess) {
      setStep('options-error');
      return;
    }
    const needsHandover = result.data.spaces.some((item) =>
      removed.spaceIds.includes(item.space.spaceId),
    );
    if (needsHandover) setStep('handover');
    else {
      setStep(null);
      perform(data);
    }
  }

  function submit(values: UpdateUserRolesRequest) {
    void proceed({
      ...values,
      roles: [...new Set([Role.EMPLOYEE, ...values.roles])],
      departmentId: values.departmentId ?? null,
      spaceIds: values.roles.includes(Role.KNOWLEDGE_MANAGER) ? (values.spaceIds ?? []) : [],
    });
  }

  function cancelStep() {
    if (submitting.current) return;
    setStep(null);
    setRequested(null);
  }

  return {
    step,
    optionsError: options.error,
    retryOptions: () => {
      if (requested) void proceed(requested);
    },
    isPending: change.isPending,
    submit,
    cancelStep,
    handoverScope: requested ? scope(requested) : undefined,
    handover: (values: Handovers, reportError: (error: ApiError) => void) => {
      if (requested) perform({ ...requested, ...values }, reportError);
    },
  };
}

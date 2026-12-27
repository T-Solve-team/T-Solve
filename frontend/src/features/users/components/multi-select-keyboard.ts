import type { SelectProps } from 'antd';

export const onMultiSelectKeyDown: SelectProps['onInputKeyDown'] = (event) => {
  if (event.key !== 'Tab') return;

  // The open option list treats Tab like Enter. Let focus leave without toggling an option.
  event.stopPropagation();
  const { form, id } = event.currentTarget;
  if (event.shiftKey || id !== 'departmentIds') return;

  // Department's Clear button would keep focus inside the select and the list open.
  const role = form?.querySelector<HTMLInputElement>('#roles input:enabled');
  if (role) {
    event.preventDefault();
    role.focus();
  }
};

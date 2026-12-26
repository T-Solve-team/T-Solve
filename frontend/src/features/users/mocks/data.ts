import type { DepartmentRef, SpaceRef, UserAccount } from '@/shared/api';

export const WORKSPACE_ID = '00000000-0000-4000-8000-0000000000c1';
const FOREIGN_WORKSPACE_ID = '00000000-0000-4000-8000-0000000000c2';
/** Same Department ids as mocks/session.ts. */
export const IT_DEPARTMENT_ID = '00000000-0000-4000-8000-0000000000d1';
export const HR_DEPARTMENT_ID = '00000000-0000-4000-8000-0000000000d2';
export const COMPANY_DOMAIN = 'company.example';
export const IT_SPACE_ID = '00000000-0000-4000-8000-0000000000a1';
export const HR_SPACE_ID = '00000000-0000-4000-8000-0000000000a2';
export const HANDBOOK_SPACE_ID = '00000000-0000-4000-8000-0000000000a3';
export const SPACES: SpaceRef[] = [
  { spaceId: IT_SPACE_ID, name: 'IT Knowledge' },
  { spaceId: HR_SPACE_ID, name: 'HR Knowledge' },
  { spaceId: HANDBOOK_SPACE_ID, name: 'Engineering Handbook' },
];
export const DEPARTMENTS: DepartmentRef[] = [
  { departmentId: IT_DEPARTMENT_ID, name: 'IT' },
  { departmentId: HR_DEPARTMENT_ID, name: 'HR' },
];

/** The Departments with these ids by name; null when an id is unknown, given twice or not a list (AC-005.12). */
export function findDepartments(ids: unknown): DepartmentRef[] | null {
  if (!Array.isArray(ids)) return null;
  const found = DEPARTMENTS.filter((item) => ids.includes(item.departmentId)).sort((a, b) =>
    a.name.localeCompare(b.name),
  );
  return found.length === ids.length ? found : null;
}

const NAMES = [
  'Nguyễn Văn An',
  'Trần Thị Lan',
  'Đỗ Minh Quân',
  'Phạm Quốc Bảo',
  'Ngô Thị Mai',
  'Lê Thu Hương',
  'Võ Thanh Tâm',
  'Hoàng Minh Đức',
  'Bùi Anh Tuấn',
  'Cao Minh Anh',
  'Đặng Hải Yến',
  'Dương Ngọc Hà',
  'Hà Minh Châu',
  'Hồ Thanh Sơn',
  'Huỳnh Bảo Ngọc',
  'Lâm Quốc Huy',
  'Lý Thùy Dung',
  'Mai Thanh Bình',
  'Nguyễn Hoài Nam',
  'Phan Quỳnh Chi',
  'Tạ Minh Khang',
  'Trịnh Ngọc Ánh',
  'Vũ Thanh Phong',
  'Vương Khánh Linh',
];

/** Synthetic records; the foreign Workspace record exercises isolation before paging. */
export function seedUsers(): (UserAccount & { workspaceId: string; spaceIds: string[] })[] {
  return [
    ...NAMES.map((fullName, index): UserAccount & { workspaceId: string; spaceIds: string[] } => ({
      id: `10000000-0000-4000-8000-${String(index + 1).padStart(12, '0')}`,
      workspaceId: WORKSPACE_ID,
      spaceIds: index === 2 ? [IT_SPACE_ID] : index === 6 ? [HR_SPACE_ID] : [],
      fullName,
      email: `user${index + 1}@company.example`,
      roles:
        index === 0 || index === 7
          ? ['EMPLOYEE', 'ADMIN']
          : index % 4 === 0
            ? ['EMPLOYEE', 'PROJECT_MANAGER']
            : index % 4 === 1
              ? ['EMPLOYEE']
              : index % 4 === 2
                ? ['EMPLOYEE', 'KNOWLEDGE_MANAGER']
                : ['EMPLOYEE', 'TICKET_RESOLVER'],
      departments: DEPARTMENTS.slice(index % 2, (index % 2) + 1),
      status: index > 7 && index % 5 === 0 ? 'DEACTIVATED' : 'ACTIVE',
      source: 'T_SOLVE',
      deactivationReason: index > 7 && index % 5 === 0 ? 'ADMIN' : null,
      handoverOpen: false,
      lastSignInAt:
        index % 6 === 0 ? null : `2026-10-${String(index + 1).padStart(2, '0')}T08:00:00Z`,
    })),
    {
      id: '20000000-0000-4000-8000-000000000099',
      workspaceId: FOREIGN_WORKSPACE_ID,
      spaceIds: [],
      fullName: 'Other Workspace',
      email: 'foreign@other.example',
      roles: ['EMPLOYEE'],
      departments: [],
      status: 'ACTIVE',
      lastSignInAt: null,
      source: 'T_SOLVE',
      deactivationReason: null,
      handoverOpen: false,
    },
  ];
}

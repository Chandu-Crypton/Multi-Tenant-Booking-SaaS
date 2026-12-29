export type TenantStatus = "ACTIVE" | "SUSPENDED" | "PENDING";
export type TenantPlan = "FREE" | "PRO" | "ENTERPRISE";
export type UserRole = "OWNER" | "MANAGER" | "STAFF" | "CLIENT";
export type ResourceType = "ROOM" | "DESK" | "MACHINE" | "CHAIR";
export type BookingStatus = "PENDING" | "CONFIRMED" | "CANCELLED" | "COMPLETED";

export interface ApiErrorResponse {
  code: string;
  message: string;
  details: Record<string, unknown>;
}

export interface UserSummary {
  id: string;
  tenantId: string;
  tenantSlug: string;
  email: string;
  fullName: string;
  role: UserRole;
}

export interface TenantSummary {
  id: string;
  slug: string;
  name: string;
  status: TenantStatus;
  plan: TenantPlan;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  expiresInSeconds: number;
  user: UserSummary;
  tenant: TenantSummary;
}

export interface StaffMember {
  id: string;
  userId: string;
  displayName: string;
  workingHours: Record<string, unknown>;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ResourceItem {
  id: string;
  name: string;
  type: ResourceType;
  capacity: number;
  description: string | null;
  active: boolean;
  staffIds: string[];
  createdAt: string;
  updatedAt: string;
}

export interface AvailabilityRule {
  id: string;
  resourceId: string;
  dayOfWeek: number;
  startTime: string;
  endTime: string;
  slotDurationMinutes: number;
  createdAt: string;
}

export interface TimeSlot {
  startAt: string;
  endAt: string;
  available: boolean;
}

export interface BookingItem {
  id: string;
  resourceId: string;
  staffId: string | null;
  clientId: string;
  startAt: string;
  endAt: string;
  status: BookingStatus;
  notes: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

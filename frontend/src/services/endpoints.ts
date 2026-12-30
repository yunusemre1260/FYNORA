import { privacyNoticeVersion } from '../config/site';
import { buildParams, del, get, patch, post, put } from './api';
import type { AdminClaimDetail, AdminInstitution, AdminMatch, AdminPrivacyRequest, AdminStats, AuthResponse, Category, ClaimEvidence, FinderClaim, ClaimSummary, FlagReason, FlaggedReport, InstitutionOption, ListingAllowance, MatchDetail, MatchSummary, MyClaimDetail, MyReportDetail, Notification, Page, Photo, PrivacyOverview, PrivacyRequest, PrivacyRequestType, ReportDetail, ReportFlag, ReportPayload, ReportSummary } from '../types/api';

export const authApi = {
  login: (email: string, password: string) => post<AuthResponse>('/auth/login', { email, password }),
  register: (fullName: string, email: string, password: string) => post<AuthResponse>('/auth/register', { fullName, email, password, privacyNoticeVersion }),
  requestPasswordReset: (email: string) => post<void>('/auth/password-reset', { email }),
  verifyEmail: (token: string) => post<void>('/auth/verify-email', { token }),
  confirmPasswordReset: (token: string, newPassword: string) => post<void>('/auth/password-reset/confirm', { token, newPassword }),
};
interface Profile { id: number; fullName: string; email: string; emailNotifications: boolean; emailVerified: boolean }
export const profileApi = {
  get: () => get<Profile>('/users/me'),
  setEmailNotifications: (enabled: boolean) => put<Profile>('/users/me/email-notifications', { enabled }),
  resendVerification: () => post<void>('/users/me/verification-email'),
  update: (fullName: string) => put<Profile>('/users/me', { fullName }),
  changePassword: (currentPassword: string, newPassword: string) => put<void>('/users/me/password', { currentPassword, newPassword }),
};
export const privacyApi = {
  overview: () => get<PrivacyOverview>('/users/me/privacy'),
  noticeShown: () => post<void>('/users/me/privacy/notice', { version: privacyNoticeVersion }),
  createRequest: (type: PrivacyRequestType, message: string) => post<PrivacyRequest>('/users/me/privacy/requests', { type, message }),
  exportData: () => get<Record<string, unknown>>('/users/me/privacy/export'),
  deleteAccount: (password: string) => post<void>('/users/me/delete', { password }),
  adminList: (open: boolean) => get<AdminPrivacyRequest[]>('/admin/privacy-requests', { params: { open } }),
  answer: (id: number, accepted: boolean, answer: string) => post<AdminPrivacyRequest>(`/admin/privacy-requests/${id}/answer`, { accepted, answer }),
};
export const statsApi = { get: () => get<AdminStats>('/admin/stats') };
export const categoryApi = {
  list: () => get<Category[]>('/categories'),
  adminList: () => get<Category[]>('/admin/categories'),
  create: (body: { name: string; description?: string; parentId?: number | null }) => post<Category>('/admin/categories', body),
  update: (id: number, body: { name: string; description?: string; parentId?: number | null }) => put<Category>(`/admin/categories/${id}`, body),
  setStatus: (id: number, active: boolean) => patch<Category>(`/admin/categories/${id}/status`, { active }),
};
export const institutionApi = {
  list: () => get<InstitutionOption[]>('/institutions'),
  adminList: () => get<AdminInstitution[]>('/admin/institutions'),
  create: (body: { name: string; code: string; contactEmail?: string | null; address?: string | null }) => post<AdminInstitution>('/admin/institutions', body),
  update: (id: number, body: { name: string; code: string; contactEmail?: string | null; address?: string | null }) => put<AdminInstitution>(`/admin/institutions/${id}`, body),
  setStatus: (id: number, active: boolean) => patch<AdminInstitution>(`/admin/institutions/${id}/status`, { active }),
  assignManager: (id: number, email: string) => post<AdminInstitution>(`/admin/institutions/${id}/managers`, { email }),
  removeManager: (id: number, userId: number) => del<AdminInstitution>(`/admin/institutions/${id}/managers/${userId}`),
};
export const reportApi = {
  search: (filters: Record<string, unknown>) => get<Page<ReportSummary>>('/reports', { params: buildParams(filters) }),
  detail: (id: number) => get<ReportDetail>(`/reports/${id}`),
  create: (body: ReportPayload) => post<ReportDetail>('/reports', body),
  update: (id: number, body: ReportPayload) => put<ReportDetail>(`/reports/${id}`, body),
  allowance: () => get<ListingAllowance>('/reports/my/allowance'),
  flag: (id: number, reason: FlagReason) => post<void>(`/reports/${id}/flags`, { reason }),
  adminFlagged: () => get<FlaggedReport[]>('/admin/reports/flagged'),
  adminFlags: (id: number) => get<ReportFlag[]>(`/admin/reports/${id}/flags`),
  close: (id: number) => patch<ReportDetail>(`/reports/${id}/close`),
  my: (page = 0, size = 12) => get<Page<ReportSummary>>('/reports/my', { params: { page, size, sort: 'createdAt,DESC' } }),
  myDetail: (id: number) => get<MyReportDetail>(`/reports/my/${id}`),
  uploadPhoto: (id: number, file: File, caption?: string) => {
    const form = new FormData(); form.append('file', file); if (caption) form.append('caption', caption);
    return post<Photo>(`/reports/${id}/photos`, form, { headers: { 'Content-Type': 'multipart/form-data' } });
  },
  deletePhoto: (reportId: number, photoId: number) => del<void>(`/reports/${reportId}/photos/${photoId}`),
  adminPending: (page = 0, size = 10) => get<Page<ReportSummary>>('/admin/reports/pending', { params: { page, size, sort: 'createdAt,ASC' } }),
  adminDetail: (id: number) => get<MyReportDetail>(`/admin/reports/${id}`),
  moderate: (id: number, action: 'approve' | 'reject' | 'archive', note?: string) => patch<MyReportDetail>(`/admin/reports/${id}/${action}`, action === 'archive' ? undefined : { note }),
  institutionReports: (institutionId: number, page = 0, size = 12) => get<Page<ReportSummary>>(`/institutions/${institutionId}/reports`, { params: { page, size, sort: 'createdAt,DESC' } }),
};
export const matchApi = {
  forReport: (reportId: number) => get<MatchSummary[]>(`/reports/my/${reportId}/matches`),
  detail: (reportId: number, matchId: number) => get<MatchDetail>(`/reports/my/${reportId}/matches/${matchId}`),
  adminList: (params: Record<string, unknown>) => get<Page<AdminMatch>>('/admin/matches', { params: buildParams(params) }),
  adminDetail: (id: number) => get<AdminMatch>(`/admin/matches/${id}`),
  dismiss: (id: number, note?: string) => patch<AdminMatch>(`/admin/matches/${id}/dismiss`, { note }),
};
export const claimApi = {
  create: (body: { itemReportId: number; matchSuggestionId?: number | null; justification: string; verificationDetails: string; evidences: { description: string }[] }) => post<MyClaimDetail>('/claims', body),
  my: (page = 0, size = 10) => get<Page<ClaimSummary>>('/claims/my', { params: { page, size, sort: 'createdAt,DESC' } }),
  myDetail: (id: number) => get<MyClaimDetail>(`/claims/my/${id}`),
  cancel: (id: number) => patch<MyClaimDetail>(`/claims/${id}/cancel`),
  uploadEvidence: (id: number, file: File, description: string) => {
    const form = new FormData(); form.append('file', file); form.append('description', description);
    return post<ClaimEvidence>(`/claims/${id}/evidences`, form, { headers: { 'Content-Type': 'multipart/form-data' } });
  },
  forMyReport: (reportId: number) => get<FinderClaim[]>(`/reports/my/${reportId}/claims`),
  dropOff: (reportId: number, place: string) => patch<void>(`/reports/my/${reportId}/drop-off`, { place }),
  finderAccept: (id: number) => patch<FinderClaim>(`/claims/${id}/finder/accept`),
  finderReject: (id: number) => patch<FinderClaim>(`/claims/${id}/finder/reject`),
  finderRevoke: (id: number) => patch<FinderClaim>(`/claims/${id}/finder/revoke`),
  finderComplete: (id: number, code: string) => post<FinderClaim>(`/claims/${id}/finder/complete`, { code }),
  proposeMeeting: (id: number, body: { place: string; meetingAt: string }) => put<void>(`/claims/${id}/meeting`, body),
  acceptMeeting: (id: number, body: { place: string; meetingAt: string }) => patch<void>(`/claims/${id}/meeting/accept`, body),
  received: (id: number) => post<MyClaimDetail>(`/claims/${id}/received`),
  reportProblem: (id: number, note: string) => post<void>(`/claims/${id}/problem`, { note }),
  adminList: (params: Record<string, unknown>) => get<Page<ClaimSummary & { claimantFullName: string; direct?: boolean }>>('/admin/claims', { params: buildParams(params) }),
  adminDetail: (id: number) => get<AdminClaimDetail>(`/admin/claims/${id}`),
  approve: (id: number, note?: string) => patch<AdminClaimDetail>(`/admin/claims/${id}/approve`, { note }),
  reject: (id: number, note?: string) => patch<AdminClaimDetail>(`/admin/claims/${id}/reject`, { note }),
  revoke: (id: number, note?: string) => patch<AdminClaimDetail>(`/admin/claims/${id}/revoke`, { note }),
  handover: (id: number, notes?: string) => post<AdminClaimDetail>(`/admin/claims/${id}/handover`, { notes }),
};
export const notificationApi = {
  list: (page = 0, size = 15) => get<Page<Notification>>('/notifications', { params: { page, size, sort: 'createdAt,DESC' } }),
  unreadCount: () => get<{ unreadCount: number }>('/notifications/unread-count'),
  markRead: (id: number) => patch<Notification>(`/notifications/${id}/read`),
  readAll: () => patch<{ updatedCount: number }>('/notifications/read-all'),
};

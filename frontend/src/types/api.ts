export type Role = 'USER' | 'SUPER_ADMIN';
export type ReportType = 'LOST' | 'FOUND';
export type ReportStatus = 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'CLOSED' | 'ARCHIVED';
export type MatchStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'EXPIRED';
export type ClaimStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'COMPLETED';
export type NotificationType = 'MATCH_SUGGESTED' | 'CLAIM_CREATED' | 'CLAIM_APPROVED' | 'CLAIM_REJECTED' | 'CLAIM_CANCELLED' | 'HANDOVER_COMPLETED' | 'CLAIM_COMPLETED' | 'SYSTEM' | 'CLAIM_SUBMITTED';

export interface ApiResponse<T> { success: boolean; message?: string; data: T; timestamp?: string; }
export interface ErrorResponse { success: false; code: string; message: string; fieldErrors?: Record<string, string>; path?: string; timestamp?: string; }
export interface Page<T> { content: T[]; totalElements: number; totalPages: number; number: number; size: number; first: boolean; last: boolean; }

export interface AuthResponse { id: number; fullName: string; email: string; role: Role; institutionManager: boolean; accessToken: string; tokenType: string; expiresInSeconds: number; }
export interface InstitutionOption { id: number; name: string; }
export interface InstitutionManager { userId: number; fullName: string; email: string; }
export interface AdminInstitution { id: number; name: string; code: string; contactEmail?: string | null; address?: string | null; active: boolean; managers: InstitutionManager[]; }
export interface Category { id: number; name: string; description?: string | null; parentId?: number | null; active: boolean; children: Category[]; }
export interface ReportSummary { id: number; type: ReportType; title: string; categoryId: number; categoryName: string; subCategoryId?: number | null; subCategoryName?: string | null; institutionId?: number | null; institutionName?: string | null; brand?: string | null; color?: string | null; location: string; incidentAt: string; status: ReportStatus; createdAt: string; publishedAt?: string | null; previewImage?: string | null; }
export interface Photo { id: number; contentType: string; caption?: string | null; displayOrder?: number | null; url: string; }
export interface ReportDetail { id: number; type: ReportType; title: string; description: string; categoryId: number; categoryName: string; subCategoryId?: number | null; subCategoryName?: string | null; institutionId?: number | null; institutionName?: string | null; brand?: string | null; color?: string | null; model?: string | null; distinguishingFeatures?: string | null; location: string; incidentAt: string; status: ReportStatus; createdAt: string; updatedAt?: string; publishedAt?: string | null; photos: Photo[]; handoverMode?: HandoverMode | null; ownerQuestion?: string | null; }
export interface MyReportDetail { details: ReportDetail; privateDetails?: { secretDetails?: string | null; verificationHint?: string | null } | null; moderationNote?: string | null; dropOffPlace?: string | null; }
export interface ReportPayload { title: string; description: string; categoryId: number; subCategoryId?: number | null; type: ReportType; incidentAt: string; location: string; brand?: string | null; color?: string | null; model?: string | null; distinguishingFeatures?: string | null; institutionId?: number | null; handoverMode?: HandoverMode | null; dropOffPlace?: string | null; ownerQuestion?: string | null; noValuables?: boolean | null; }

/** Kurumsuz buluntu ilanında eşyanın sahibine ulaşma yolu. */
export type HandoverMode = 'SECURITY_DESK' | 'IN_PERSON';
export interface Meeting { place: string; meetingAt: string; proposedByMe: boolean; accepted: boolean; code?: string | null; }
export interface DirectInfo { mode: HandoverMode; question?: string | null; dropOffPlace?: string | null; meeting?: Meeting | null; problemReported: boolean; }
export interface FinderClaim { id: number; status: ClaimStatus; lostInfo?: string | null; answer?: string | null; createdAt: string; meeting?: Meeting | null; problemReported: boolean; }
export interface AdminDirectInfo { mode: HandoverMode; question?: string | null; dropOffPlace?: string | null; place?: string | null; meetingAt?: string | null; accepted: boolean; finderProblem?: string | null; claimantProblem?: string | null; }

export interface MatchSummary { id: number; reportId: number; reportTitle: string; reportType: ReportType; counterReportId: number; counterReportTitle: string; counterReportType: ReportType; similarityScore: number; scorePercent: number; confidenceLabel: string; status: MatchStatus; createdAt: string; }
export interface ScoreBreakdownItem { criterion: string; weight: number; score: number; available: boolean; }
export interface MatchDetail { match: MatchSummary; counterReport: ReportDetail; breakdown: ScoreBreakdownItem[]; }
export interface AdminMatch extends Omit<MatchSummary, 'reportId' | 'reportTitle' | 'reportType' | 'counterReportId' | 'counterReportTitle' | 'counterReportType'> { scoreBreakdown?: string; breakdown: ScoreBreakdownItem[]; lostReport: { id: number; title: string; type: ReportType; status: ReportStatus; categoryName?: string; institutionName?: string; location?: string; incidentAt?: string }; foundReport: { id: number; title: string; type: ReportType; status: ReportStatus; categoryName?: string; institutionName?: string; location?: string; incidentAt?: string }; decidedBy?: number | null; decidedAt?: string | null; decisionNote?: string | null; updatedAt: string; }

export interface ClaimEvidence { id: number; description?: string | null; contentType?: string | null; file: boolean; downloadUrl?: string | null; }
export interface ClaimSummary { id: number; status: ClaimStatus; reportId: number; reportTitle: string; reportStatus: ReportStatus; institutionId?: number | null; institutionName?: string | null; createdAt: string; updatedAt: string; decidedAt?: string | null; }
export interface OwnerHandover { id: number; status: string; handedOverAt?: string | null; }
export interface MyClaimDetail { id: number; pickupAddress?: string | null; status: ClaimStatus; reportId: number; reportTitle: string; reportType: ReportType; reportStatus: ReportStatus; institutionId?: number | null; institutionName?: string | null; matchSuggestionId?: number | null; justification: string; verificationDetails: string; evidences: ClaimEvidence[]; decidedAt?: string | null; decisionNote?: string | null; handover?: OwnerHandover | null; direct?: DirectInfo | null; createdAt: string; updatedAt: string; }
export interface AdminStats { flaggedReports: number; publishedLost: number; publishedFound: number; pendingReview: number; pendingClaims: number; awaitingHandover: number; returnedItems: number; returnRatePercent?: number | null; topLostCategories: { name: string; count: number}[]; longestWaiting: { reportId: number; title: string; location: string; publishedAt: string }[]; }
export interface AdminClaimDetail extends Omit<MyClaimDetail, 'handover' | 'pickupAddress' | 'direct'> { direct?: AdminDirectInfo | null; claimantId: number; claimantFullName: string; reportReporterId?: number | null; matchSimilarityScore?: number | null; decidedBy?: number | null; handover?: { id: number; status: string; handedOverAt?: string | null; notes?: string | null; performedBy?: number | null; receivedBy?: number | null; confirmationCode?: string | null } | null; }
export type PrivacyRequestType = 'INFORMATION' | 'CORRECTION' | 'ERASURE' | 'THIRD_PARTY_NOTICE' | 'AUTOMATED_ANALYSIS_OBJECTION' | 'DAMAGES';
export interface PrivacyRequest { id: number; type: PrivacyRequestType; message: string; status: 'OPEN' | 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN'; createdAt: string; dueAt: string; answer?: string | null; answeredAt?: string | null; }
export interface AdminPrivacyRequest { request: PrivacyRequest; userId: number; fullName: string; email: string; }
export interface PrivacyOverview { noticeVersion?: string | null; noticeShownAt?: string | null; requests: PrivacyRequest[]; }
export interface Notification { id: number; type: NotificationType; title: string; content: string; read: boolean; readAt?: string | null; referenceType?: string | null; referenceId?: number | null; createdAt: string; }
export type FlagReason = 'FAKE' | 'PERSONAL_DATA' | 'INAPPROPRIATE';
export interface ReportFlag { reason: FlagReason; status: 'OPEN' | 'UPHELD' | 'DISMISSED'; flaggedBy: string; counted: boolean; createdAt: string; }
export interface FlaggedReport { report: ReportSummary; flagCount: number; }
/** Kullanıcı şu an ilan verebilir mi; nextAt doluysa günlük sınır dolmuştur. */
export interface ListingAllowance { emailVerificationNeeded: boolean; dailyLimit: number | null; nextAt: string | null; directHandover?: boolean; }

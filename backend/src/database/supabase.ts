import { Env } from '../config/env';

export class UniqueViolationError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'UniqueViolationError';
  }
}

export interface ActiveSessionVerification {
  session_id: string;
  revoked_at_ms: number | null;
  account_status: string;
  user_role: 'user' | 'owner';
}

export interface UserAccountRow {
  id: string;
  phone_e164: string;
  country_iso2: string;
  calling_code: string;
  pin_hash: string;
  role: 'user' | 'owner';
  failed_login_count: number;
  locked_until_ms: number | null;
  account_status: string;
  recovery_code_hash?: string | null;
  recovery_code_updated_at_ms?: number | null;
  recovery_failed_count?: number;
  recovery_locked_until_ms?: number | null;
  email?: string | null;
}

export interface PinResetOtpRow {
  id: string;
  user_id: string;
  phone_e164: string;
  email: string;
  otp_hash: string;
  attempts: number;
  expires_at_ms: number;
  used_at_ms: number | null;
  reset_completed_at_ms: number | null;
  created_at_ms: number;
}

export interface UserPrivatePinRow {
  id: string;
  pin_hash: string;
  failed_login_count: number;
  locked_until_ms: number | null;
  account_status: string;
  private_pin_hash: string | null;
  private_pin_failed_count: number;
  private_pin_locked_until_ms: number | null;
  private_pin_updated_at_ms: number | null;
}

export interface UserProfileBasicRow {
  display_name: string;
  about_text: string;
  avatar_media_id: string | null;
}

export interface OwnProfileRow {
  id: string;
  phone_e164: string;
  display_name: string;
  about_text: string;
  avatar_media_id: string | null;
  is_online: boolean;
  last_seen_ms: number | null;
  email?: string | null;
}

export interface SessionRecordRow {
  id: string;
  user_id: string;
  device_id: string;
  refresh_token_hash: string;
  expires_at_ms: number;
  revoked_at_ms: number | null;
  last_used_at_ms?: number | null;
}

export interface ActiveSessionRow {
  session_id: string;
  device_id: string;
  device_name: string;
  platform: string;
  app_version: string;
  last_used_at_ms: number;
  created_at_ms: number;
}

export interface PublicUserSearchRow {
  id: string;
  display_name: string;
  about_text: string;
  avatar_media_id: string | null;
  is_online: boolean;
  last_seen_ms: number | null;
}

export interface ConversationQueryRow {
  id: string;
  type: 'direct' | 'group';
  last_message_id: string | null;
  last_message_preview: string | null;
  last_message_type: string | null;
  last_message_sender_id: string | null;
  last_message_at_ms: number | null;
  unread_count: number;
  updated_at_ms: number;
  peer_user_id: string;
  peer_display_name: string;
  peer_avatar_media_id: string | null;
  peer_about_text: string;
  peer_is_online: boolean;
  peer_last_seen_ms: number | null;
  blocked_by_me: boolean;
  blocked_me: boolean;
  is_pinned?: boolean;
  pinned_at_ms?: number | null;
  is_archived?: boolean;
  archived_at_ms?: number | null;
  muted_until_ms?: number | null;
  custom_sound_uri?: string | null;
  custom_sound_label?: string | null;
  marked_unread?: boolean;
}

export interface CallHistoryQueryRow {
  call_id: string;
  conversation_id: string;
  caller_id: string;
  peer_user_id: string;
  peer_display_name: string;
  peer_avatar_media_id: string | null;
  call_type: 'audio' | 'video';
  status: 'ringing' | 'accepted' | 'rejected' | 'missed' | 'ended' | 'failed';
  direction: 'incoming' | 'outgoing';
  started_at_ms: number;
  answered_at_ms: number | null;
  ended_at_ms: number | null;
  duration_seconds: number;
}

export interface NotificationEndpointRow {
  id: string;
  user_id: string;
  device_id: string;
  transport: string;
  endpoint_url: string | null;
  updated_at_ms: number;
}

export interface MessageQueryRow {
  id: string;
  conversation_id: string;
  sender_id: string;
  client_message_id: string;
  message_type: 'text' | 'image' | 'video' | 'voice' | 'audio' | 'file' | 'call_log';
  body_text: string | null;
  media_id: string | null;
  reply_to_message_id: string | null;
  deleted_for_all_at_ms: number | null;
  created_at_ms: number;
  media_category: string | null;
  original_filename: string | null;
  mime_type: string | null;
  size_bytes: number | null;
  duration_ms: number | null;
  width: number | null;
  height: number | null;
  delivered_at_ms: number | null;
  read_at_ms: number | null;
}

export interface MediaObjectRow {
  id: string;
  owner_user_id: string;
  conversation_id: string | null;
  category: string;
  storage_bucket: string;
  storage_path: string;
  original_filename: string;
  mime_type: string;
  size_bytes: number;
  upload_status: string;
  created_at_ms?: number;
}

export interface BlockedUserRow {
  user_id: string;
  display_name: string;
  avatar_media_id: string | null;
  blocked_at_ms: number;
}

export interface OwnerTrackedUserDbRow {
  user_id: string;
  display_name: string;
  country_iso2: string;
  phone_e164: string;
  account_status?: string;
  user_role?: string;
  is_online: boolean;
  last_seen_ms: number | null;
  created_at_ms: number;
  approx_city?: string | null;
  approx_country?: string | null;
  approx_location_updated_at_ms?: number | null;
  ban_reason?: string | null;
  banned_at_ms?: number | null;
  latest_device_name: string | null;
  latest_platform: string | null;
  latest_app_version: string | null;
  active_session_count: number;
  open_reports_count?: number;
}

export interface OwnerBannedPhoneDbRow {
  phone_e164: string;
  user_id: string | null;
  display_name: string;
  country_iso2: string;
  account_status: string;
  reason: string | null;
  banned_at_ms: number;
}

export interface OwnerBannedPhonesDbResult {
  total_count: number;
  banned_phones: OwnerBannedPhoneDbRow[];
}

export interface OwnerSnapshotDbResult {
  summary: {
    total_registered_users: number;
    currently_online_users: number;
    active_last_24h_users: number;
    active_sessions_count: number;
    suspended_users_count?: number;
    open_reports_count?: number;
  };
  total_count: number;
  users: OwnerTrackedUserDbRow[];
}

export interface OwnerReportDbRow {
  report_id: string;
  reporter_user_id: string;
  reporter_name: string;
  reporter_phone_e164: string;
  target_user_id: string;
  target_name: string;
  target_phone_e164: string;
  target_account_status: string;
  target_country_iso2?: string | null;
  target_approx_city: string | null;
  target_approx_country: string | null;
  message_id: string | null;
  reason: string;
  details: string | null;
  status: string;
  created_at_ms: number;
  resolved_at_ms: number | null;
  resolution_note: string | null;
}

export interface OwnerReportsDbResult {
  open_count: number;
  total_count: number;
  reports: OwnerReportDbRow[];
}

export interface DatabaseClient {
  consumeRateLimit(
    bucketKey: string,
    maxRequests: number,
    windowMs: number,
    blockMs: number,
    nowMs: number
  ): Promise<{ allowed: boolean; retryAfterSeconds: number }>;

  verifyActiveSession(sessionId: string, userId: string): Promise<ActiveSessionVerification | null>;

  findActiveUserByPhone(phoneE164: string): Promise<UserAccountRow | null>;

  findAnyUserByPhone(phoneE164: string): Promise<{ id: string; account_status?: string } | null>;
  isPhoneBanned(phoneE164: string): Promise<{ reason: string | null; banned_at_ms: number } | null>;

  registerUserAccount(input: {
    userId: string;
    phoneE164: string;
    countryIso2: string;
    callingCode: string;
    pinHash: string;
    displayName: string;
    deviceId: string;
    deviceName: string;
    appVersion: string;
    sessionId: string;
    refreshHash: string;
    expiresAtMs: number;
    nowMs: number;
  }): Promise<void>;

  recordFailedLogin(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void>;

  getUserProfileBasic(userId: string): Promise<UserProfileBasicRow | null>;

  completeLoginSession(input: {
    userId: string;
    deviceId: string;
    deviceName: string;
    appVersion: string;
    sessionId: string;
    refreshHash: string;
    expiresAtMs: number;
    nowMs: number;
  }): Promise<void>;

  getSessionById(sessionId: string): Promise<SessionRecordRow | null>;
  revokeSessionById(sessionId: string, userId: string | null, nowMs: number): Promise<void>;
  rotateRefreshSession(
    sessionId: string,
    refreshHash: string,
    expiresAtMs: number,
    lastUsedAtMs: number
  ): Promise<void>;
  listActiveUserSessions(userId: string, nowMs: number): Promise<ActiveSessionRow[]>;
  findSessionForRevoke(sessionId: string, userId: string): Promise<{ id: string } | null>;
  revokeAllUserSessions(userId: string, exceptSessionId: string | null, nowMs: number): Promise<void>;
  updateUserLoginPin(userId: string, pinHash: string, nowMs: number): Promise<void>;
  findUserRecoveryByPhone(phoneE164: string): Promise<UserAccountRow | null>;
  setRecoveryCodeHash(userId: string, recoveryCodeHash: string, nowMs: number): Promise<void>;
  recordFailedRecoveryAttempt(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void>;
  completeLoginPinRecovery(userId: string, newPinHash: string, nowMs: number): Promise<void>;
  findUserPinResetByPhone(phoneE164: string): Promise<{
    id: string;
    phone_e164: string;
    email: string | null;
    account_status: string;
    role: 'user' | 'owner';
  } | null>;
  findUserByEmail(email: string): Promise<{ id: string } | null>;
  updateUserEmail(userId: string, email: string | null, nowMs: number): Promise<void>;
  invalidateActivePinResetOtps(userId: string, nowMs: number): Promise<void>;
  createPinResetOtp(input: {
    id: string;
    userId: string;
    phoneE164: string;
    email: string;
    otpHash: string;
    expiresAtMs: number;
    createdAtMs: number;
  }): Promise<void>;
  getLatestUnusedPinResetOtp(phoneE164: string): Promise<PinResetOtpRow | null>;
  getLatestPinResetOtpCreatedAt(phoneE164: string): Promise<number | null>;
  getPinResetOtpById(otpId: string): Promise<PinResetOtpRow | null>;
  incrementPinResetOtpAttempts(
    otpId: string,
    attempts: number,
    invalidateAtMs: number | null
  ): Promise<void>;
  markPinResetOtpUsed(otpId: string, nowMs: number): Promise<void>;
  markPinResetOtpCompleted(otpId: string, nowMs: number): Promise<void>;

  searchPublicUserByPhone(
    requesterId: string,
    phoneE164: string,
    nameFilter?: string
  ): Promise<PublicUserSearchRow | null>;

  getOwnProfileDetail(userId: string): Promise<OwnProfileRow | null>;
  findCompletedProfileAvatarMedia(mediaId: string, userId: string): Promise<{ id: string } | null>;
  updateOwnProfile(
    userId: string,
    displayName: string,
    aboutText: string,
    avatarMediaId: string | null,
    nowMs: number
  ): Promise<void>;

  findActiveUserPinHash(userId: string): Promise<{ pin_hash: string } | null>;
  listUserMediaPaths(
    userId: string
  ): Promise<Array<{ id: string; storage_path: string; storage_bucket: string }>>;
  deleteUserAccountTx(userId: string, nowMs: number): Promise<void>;

  listUserConversations(userId: string): Promise<ConversationQueryRow[]>;
  listUserPrivateConversations(userId: string): Promise<ConversationQueryRow[]>;
  isConversationPrivate(conversationId: string): Promise<boolean | null>;
  getUserConversationPrivacyState(
    conversationId: string,
    userId: string
  ): Promise<{ isConversationPrivate: boolean; userMovedToPrivate: boolean; deletedAtMs: number | null } | null>;
  getMembersPrivateFlags(conversationId: string, memberIds: string[]): Promise<Record<string, boolean>>;
  findDirectConversationIdByKey(directKey: string): Promise<string | null>;
  isActiveUserExists(userId: string): Promise<boolean>;
  getOrCreateDirectConversation(
    currentUserId: string,
    targetUserId: string,
    newConvId: string,
    directKey: string,
    nowMs: number,
    isPrivate?: boolean
  ): Promise<string>;
  listConversationMemberIds(conversationId: string): Promise<string[]>;
  isBlockedBetween(userA: string, userB: string): Promise<boolean>;

  getUserPrivatePinState(userId: string): Promise<UserPrivatePinRow | null>;
  setPrivatePinHash(userId: string, privatePinHash: string, updatedAtMs: number): Promise<void>;
  recordFailedPrivatePinAttempt(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void>;
  clearPrivatePinLockout(userId: string, nowMs: number): Promise<void>;

  listConversationMessages(
    conversationId: string,
    beforeTs: number | null,
    beforeId: string | null,
    limit: number,
    userId?: string | null
  ): Promise<MessageQueryRow[]>;
  upsertUserConversationSettings(input: {
    userId: string;
    conversationId: string;
    nowMs: number;
    isPinned?: boolean;
    pinnedAtMs?: number | null;
    isArchived?: boolean;
    archivedAtMs?: number | null;
    mutedUntilMs?: number | null;
    customSoundUri?: string | null;
    customSoundLabel?: string | null;
    markedUnread?: boolean;
    clearedAtMs?: number | null;
    deletedAtMs?: number | null;
    movedToPrivate?: boolean;
    movedToPrivateAtMs?: number | null;
  }): Promise<void>;
  getConversationPeerProfile(
    conversationId: string,
    viewerUserId: string
  ): Promise<(PublicUserSearchRow & { blocked_by_me: boolean; blocked_me: boolean }) | null>;
  getSingleMessageDetail(messageId: string): Promise<MessageQueryRow | null>;
  findMessageByClientId(senderId: string, clientMessageId: string): Promise<{ id: string } | null>;
  findCompletedConversationMedia(
    mediaId: string
  ): Promise<{ id: string; owner_user_id: string; conversation_id: string | null } | null>;
  sendChatMessageTx(input: {
    messageId: string;
    conversationId: string;
    senderId: string;
    clientMessageId: string;
    messageType: string;
    bodyText: string | null;
    mediaId: string | null;
    replyToMessageId: string | null;
    preview: string;
    recipientIds: string[];
    nowMs: number;
  }): Promise<void>;
  markMessageReceiptsTx(
    conversationId: string,
    userId: string,
    messageIds: string[],
    type: 'delivered' | 'read',
    nowMs: number
  ): Promise<void>;
  findMessageForDelete(
    messageId: string
  ): Promise<{ id: string; conversation_id: string; sender_id: string; media_id: string | null } | null>;
  deleteOwnMessageTx(
    messageId: string,
    conversationId: string,
    mediaId: string | null,
    nowMs: number
  ): Promise<void>;
  hideMessageForUser(userId: string, messageId: string, nowMs: number): Promise<void>;

  insertMediaObject(input: {
    id: string;
    ownerUserId: string;
    conversationId: string | null;
    category: string;
    storageBucket: string;
    storagePath: string;
    originalFilename: string;
    mimeType: string;
    sizeBytes: number;
    durationMs: number | null;
    width: number | null;
    height: number | null;
    uploadStatus?: 'pending' | 'completed';
    createdAtMs: number;
  }): Promise<void>;
  completeMediaObjectUpload(mediaId: string, sizeBytes: number): Promise<void>;
  deleteMediaObjectRow(mediaId: string): Promise<void>;
  findMediaObjectById(mediaId: string): Promise<MediaObjectRow | null>;
  listExpiredNonProfileMediaObjects(
    cutoffMs: number,
    limit?: number
  ): Promise<Array<{ id: string; storage_bucket: string; storage_path: string }>>;
  purgeExpiredRetentionData(
    cutoffMs: number,
    purgedMediaIds: string[]
  ): Promise<{ deletedMessages: number; deletedCalls: number; deletedMediaRows: number }>;
  listUserNonProfileMediaPaths(
    userId: string
  ): Promise<Array<{ id: string; storage_bucket: string; storage_path: string }>>;
  wipeAllUserMediaAndChats(
    userId: string,
    purgedMediaIds: string[],
    nowMs: number
  ): Promise<{
    wipedAtMs: number;
    clearedConversations: number;
    deletedCalls: number;
    deletedMediaObjects: number;
  }>;
  isUserBlockedBy(blockerId: string, blockedId: string): Promise<boolean>;

  initiateCallTx(input: {
    callId: string;
    conversationId: string;
    callerId: string;
    calleeId: string;
    callType: 'audio' | 'video';
    nowMs: number;
  }): Promise<void>;
  isCallParticipant(callId: string, userId: string): Promise<boolean>;
  findCallById(
    callId: string
  ): Promise<{ id: string; status: string; started_at_ms: number; answered_at_ms: number | null } | null>;
  acceptCallTx(callId: string, userId: string, nowMs: number): Promise<void>;
  finishCallTx(
    callId: string,
    userId: string,
    nextCallStatus: string,
    participantState: string,
    endedAtMs: number,
    durationSeconds: number
  ): Promise<void>;
  listCallParticipantIds(callId: string): Promise<string[]>;
  finishActiveCallsBetweenUsers(
    userA: string,
    userB: string,
    nowMs: number
  ): Promise<Array<{ callId: string; conversationId: string; participantIds: string[] }>>;
  listUserCalls(userId: string, filter: string, limit: number): Promise<CallHistoryQueryRow[]>;
  filterParticipantCallIds(userId: string, callIds: string[]): Promise<string[]>;
  deleteCallForUser(userId: string, callId: string, nowMs: number): Promise<void>;
  deleteCallsBatchForUser(userId: string, callIds: string[], nowMs: number): Promise<void>;
  clearAllCallsForUser(userId: string, nowMs: number): Promise<void>;

  listBlockedUsers(userId: string): Promise<BlockedUserRow[]>;
  blockUser(blockerId: string, targetUserId: string, nowMs: number): Promise<void>;
  unblockUser(blockerId: string, targetUserId: string): Promise<void>;
  insertReport(input: {
    id: string;
    reporterId: string;
    targetUserId: string;
    messageId: string | null;
    reason: string;
    details: string | null;
    createdAtMs: number;
  }): Promise<void>;
  upsertNotificationEndpoint(input: {
    id: string;
    userId: string;
    deviceId: string;
    transport: string;
    endpointUrl: string | null;
    updatedAtMs: number;
  }): Promise<void>;
  listNotificationEndpointsForUser(userId: string): Promise<NotificationEndpointRow[]>;
  deleteNotificationEndpoint(userId: string, deviceId: string): Promise<void>;
  deleteAllNotificationEndpointsForUser(userId: string): Promise<void>;

  updateUserPresence(userId: string, isOnline: boolean, lastSeenMs: number): Promise<void>;
  updateUserApproxLocation(
    userId: string,
    city: string | null,
    country: string | null,
    nowMs: number
  ): Promise<void>;
  listPresencePeerIds(userId: string): Promise<string[]>;
  checkConversationPair(conversationId: string, userId: string, targetUserId: string): Promise<boolean>;

  getOwnerActivitySnapshot(input: {
    search: string | null;
    statusFilter?: 'all' | 'online' | 'suspended';
    limit: number;
    offset: number;
    last24hCutoff: number;
    nowMs: number;
  }): Promise<OwnerSnapshotDbResult>;

  findUserModerationTarget(userId: string): Promise<{
    id: string;
    phone_e164: string;
    role: 'user' | 'owner';
    account_status: string;
    display_name: string | null;
  } | null>;
  getOwnerReportsSnapshot(input: {
    status: string;
    limit: number;
    offset: number;
  }): Promise<OwnerReportsDbResult>;
  getOwnerBannedPhonesSnapshot?(input: {
    search: string | null;
    limit: number;
    offset: number;
  }): Promise<OwnerBannedPhonesDbResult>;
  getSystemServerOnline?(): Promise<{ is_online: boolean; updated_at_ms: number }>;
  setSystemServerOnline?(
    isOnline: boolean,
    updatedByUserId: string,
    nowMs: number
  ): Promise<{ is_online: boolean; updated_at_ms: number }>;
  listAllBannedPhones?(): Promise<
    Array<{
      phone_e164: string;
      user_id: string | null;
      reason: string | null;
      banned_at_ms: number;
    }>
  >;
  unbanPhoneAndRestoreTx?(input: {
    phoneE164?: string | null;
    userId?: string | null;
    nowMs: number;
  }): Promise<{ unbanned_phone_e164: string | null; restored_user_id: string | null; account_status: string } | null>;
  updateReportStatus(input: {
    reportId: string;
    status: 'open' | 'reviewed' | 'resolved' | 'dismissed';
    adminUserId: string;
    note: string | null;
    nowMs: number;
  }): Promise<boolean>;
  suspendUserAccountTx(input: {
    targetUserId: string;
    bannedByUserId: string;
    reason: string | null;
    reportId: string | null;
    nowMs: number;
  }): Promise<{ user_id: string; phone_e164: string; user_role: string } | null>;
  unsuspendUserAccountTx(input: {
    targetUserId: string;
    nowMs: number;
  }): Promise<{ user_id: string; phone_e164: string } | null>;
  purgeExpiredResolvedReports?(nowMs?: number): Promise<number>;
  deleteResolvedReportsForUser?(targetUserId: string): Promise<void>;

  listSecurityAlertsForUser(
    userId: string,
    limit?: number
  ): Promise<
    Array<{
      id: string;
      event_type: string;
      outcome: string;
      meta_json: Record<string, unknown> | null;
      created_at_ms: number;
    }>
  >;

  insertAuditLog(input: {
    id: string;
    userId: string | null;
    eventType: string;
    outcome: string;
    ipHash: string | null;
    metaJson: Record<string, string | number | boolean> | null;
    createdAtMs: number;
  }): Promise<void>;
}

/**
 * Edge-native Supabase PostgreSQL client over PostgREST + RPC REST APIs.
 * Uses Cloudflare Worker Secret `SUPABASE_SERVICE_ROLE_KEY` exclusively server-side.
 */
export class SupabaseDatabase implements DatabaseClient {
  private readonly restBase: string;

  constructor(
    supabaseUrl: string,
    private readonly serviceRoleKey: string
  ) {
    const normalized = supabaseUrl.trim().replace(/\/+$/, '');
    if (!normalized) {
      throw new Error('SUPABASE_URL secret/env is not configured.');
    }
    if (!serviceRoleKey.trim()) {
      throw new Error('SUPABASE_SERVICE_ROLE_KEY secret is not configured.');
    }
    this.restBase = `${normalized}/rest/v1`;
  }

  private headers(extra?: Record<string, string>): HeadersInit {
    const key = this.serviceRoleKey.trim();
    const base: Record<string, string> = {
      apikey: key,
      'Content-Type': 'application/json',
      ...extra,
    };
    if (key.split('.').length === 3) {
      base['Authorization'] = `Bearer ${key}`;
    }
    return base;
  }

  private async requestJson<T>(path: string, init: RequestInit): Promise<T> {
    const res = await fetch(`${this.restBase}${path}`, init);
    if (!res.ok) {
      const detail = await res.text().catch(() => '');
      if (res.status === 409 || detail.includes('"23505"') || detail.includes('duplicate_account')) {
        throw new UniqueViolationError(detail.slice(0, 240));
      }
      throw new Error(`Supabase PostgREST error ${res.status} on ${path}: ${detail.slice(0, 240)}`);
    }
    if (res.status === 204) {
      return undefined as T;
    }
    const text = await res.text();
    if (!text) return undefined as T;
    return JSON.parse(text) as T;
  }

  private async rpc<T>(fnName: string, params: Record<string, unknown>): Promise<T> {
    return this.requestJson<T>(`/rpc/${fnName}`, {
      method: 'POST',
      headers: this.headers(),
      body: JSON.stringify(params),
    });
  }

  private enc(value: string): string {
    return encodeURIComponent(value);
  }

  async consumeRateLimit(
    bucketKey: string,
    maxRequests: number,
    windowMs: number,
    blockMs: number,
    nowMs: number
  ): Promise<{ allowed: boolean; retryAfterSeconds: number }> {
    const rows = await this.rpc<Array<{ allowed: boolean; retry_after_seconds: number }>>(
      'consume_rate_limit',
      {
        p_bucket_key: bucketKey,
        p_max_requests: maxRequests,
        p_window_ms: windowMs,
        p_block_ms: blockMs,
        p_now_ms: nowMs,
      }
    );
    const first = rows[0];
    return {
      allowed: first ? Boolean(first.allowed) : true,
      retryAfterSeconds: first?.retry_after_seconds ?? 0,
    };
  }

  async verifyActiveSession(sessionId: string, userId: string): Promise<ActiveSessionVerification | null> {
    const rows = await this.rpc<ActiveSessionVerification[]>('verify_active_session', {
      p_session_id: sessionId,
      p_user_id: userId,
    });
    return rows[0] ?? null;
  }

  async findActiveUserByPhone(phoneE164: string): Promise<UserAccountRow | null> {
    const rows = await this.requestJson<UserAccountRow[]>(
      `/users?select=id,phone_e164,country_iso2,calling_code,pin_hash,role,failed_login_count,locked_until_ms,account_status&phone_e164=eq.${this.enc(phoneE164)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async findAnyUserByPhone(phoneE164: string): Promise<{ id: string; account_status?: string } | null> {
    const rows = await this.requestJson<Array<{ id: string; account_status?: string }>>(
      `/users?select=id,account_status&phone_e164=eq.${this.enc(phoneE164)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async isPhoneBanned(
    phoneE164: string
  ): Promise<{ reason: string | null; banned_at_ms: number } | null> {
    const rows = await this.requestJson<Array<{ reason: string | null; banned_at_ms: number }>>(
      `/banned_phones?select=reason,banned_at_ms&phone_e164=eq.${this.enc(phoneE164)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async registerUserAccount(input: {
    userId: string;
    phoneE164: string;
    countryIso2: string;
    callingCode: string;
    pinHash: string;
    displayName: string;
    deviceId: string;
    deviceName: string;
    appVersion: string;
    sessionId: string;
    refreshHash: string;
    expiresAtMs: number;
    nowMs: number;
  }): Promise<void> {
    await this.rpc<null>('register_user_account', {
      p_user_id: input.userId,
      p_phone_e164: input.phoneE164,
      p_country_iso2: input.countryIso2,
      p_calling_code: input.callingCode,
      p_pin_hash: input.pinHash,
      p_display_name: input.displayName,
      p_device_id: input.deviceId,
      p_device_name: input.deviceName,
      p_app_version: input.appVersion,
      p_session_id: input.sessionId,
      p_refresh_hash: input.refreshHash,
      p_expires_at_ms: input.expiresAtMs,
      p_now_ms: input.nowMs,
    });
  }

  async recordFailedLogin(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        failed_login_count: failedCount,
        locked_until_ms: lockedUntilMs,
        last_failed_login_ms: nowMs,
        updated_at_ms: nowMs,
      }),
    });
  }

  async getUserProfileBasic(userId: string): Promise<UserProfileBasicRow | null> {
    const rows = await this.requestJson<UserProfileBasicRow[]>(
      `/user_profiles?select=display_name,about_text,avatar_media_id&user_id=eq.${this.enc(userId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async completeLoginSession(input: {
    userId: string;
    deviceId: string;
    deviceName: string;
    appVersion: string;
    sessionId: string;
    refreshHash: string;
    expiresAtMs: number;
    nowMs: number;
  }): Promise<void> {
    await this.rpc<null>('complete_login_session', {
      p_user_id: input.userId,
      p_device_id: input.deviceId,
      p_device_name: input.deviceName,
      p_app_version: input.appVersion,
      p_session_id: input.sessionId,
      p_refresh_hash: input.refreshHash,
      p_expires_at_ms: input.expiresAtMs,
      p_now_ms: input.nowMs,
    });
  }

  async getSessionById(sessionId: string): Promise<SessionRecordRow | null> {
    const rows = await this.requestJson<SessionRecordRow[]>(
      `/sessions?select=id,user_id,device_id,refresh_token_hash,expires_at_ms,revoked_at_ms,last_used_at_ms&id=eq.${this.enc(sessionId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async revokeSessionById(sessionId: string, userId: string | null, nowMs: number): Promise<void> {
    const userFilter = userId ? `&user_id=eq.${this.enc(userId)}` : '';
    await this.requestJson<unknown>(`/sessions?id=eq.${this.enc(sessionId)}${userFilter}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({ revoked_at_ms: nowMs }),
    });
  }

  async rotateRefreshSession(
    sessionId: string,
    refreshHash: string,
    expiresAtMs: number,
    lastUsedAtMs: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/sessions?id=eq.${this.enc(sessionId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        refresh_token_hash: refreshHash,
        expires_at_ms: expiresAtMs,
        last_used_at_ms: lastUsedAtMs,
      }),
    });
  }

  async listActiveUserSessions(userId: string, nowMs: number): Promise<ActiveSessionRow[]> {
    return this.rpc<ActiveSessionRow[]>('list_active_user_sessions', {
      p_user_id: userId,
      p_now_ms: nowMs,
    });
  }

  async findSessionForRevoke(sessionId: string, userId: string): Promise<{ id: string } | null> {
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/sessions?select=id&id=eq.${this.enc(sessionId)}&user_id=eq.${this.enc(userId)}&revoked_at_ms=is.null&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async revokeAllUserSessions(
    userId: string,
    exceptSessionId: string | null,
    nowMs: number
  ): Promise<void> {
    const exceptFilter = exceptSessionId ? `&id=neq.${this.enc(exceptSessionId)}` : '';
    await this.requestJson<unknown>(
      `/sessions?user_id=eq.${this.enc(userId)}&revoked_at_ms=is.null${exceptFilter}`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ revoked_at_ms: nowMs }),
      }
    );
  }

  async updateUserLoginPin(userId: string, pinHash: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        pin_hash: pinHash,
        pin_algo: 'pbkdf2_sha512_v1',
        pin_updated_at_ms: nowMs,
        failed_login_count: 0,
        locked_until_ms: null,
        updated_at_ms: nowMs,
      }),
    });
  }

  async findUserRecoveryByPhone(phoneE164: string): Promise<UserAccountRow | null> {
    const rows = await this.requestJson<UserAccountRow[]>(
      `/users?select=id,phone_e164,country_iso2,calling_code,pin_hash,role,failed_login_count,locked_until_ms,account_status,recovery_code_hash,recovery_code_updated_at_ms,recovery_failed_count,recovery_locked_until_ms&phone_e164=eq.${this.enc(phoneE164)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async setRecoveryCodeHash(userId: string, recoveryCodeHash: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        recovery_code_hash: recoveryCodeHash,
        recovery_code_algo: 'pbkdf2_sha512_v1',
        recovery_code_updated_at_ms: nowMs,
        recovery_failed_count: 0,
        recovery_locked_until_ms: null,
        updated_at_ms: nowMs,
      }),
    });
  }

  async recordFailedRecoveryAttempt(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        recovery_failed_count: failedCount,
        recovery_locked_until_ms: lockedUntilMs,
        updated_at_ms: nowMs,
      }),
    });
  }

  async completeLoginPinRecovery(userId: string, newPinHash: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        pin_hash: newPinHash,
        pin_algo: 'pbkdf2_sha512_v1',
        pin_updated_at_ms: nowMs,
        failed_login_count: 0,
        locked_until_ms: null,
        recovery_failed_count: 0,
        recovery_locked_until_ms: null,
        updated_at_ms: nowMs,
      }),
    });
  }

  async findUserPinResetByPhone(phoneE164: string): Promise<{
    id: string;
    phone_e164: string;
    email: string | null;
    account_status: string;
    role: 'user' | 'owner';
  } | null> {
    const rows = await this.requestJson<
      Array<{
        id: string;
        phone_e164: string;
        email: string | null;
        account_status: string;
        role: 'user' | 'owner';
      }>
    >(
      `/users?select=id,phone_e164,email,account_status,role&phone_e164=eq.${this.enc(phoneE164)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async findUserByEmail(email: string): Promise<{ id: string } | null> {
    const normalized = email.trim().toLowerCase();
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/users?select=id&email=eq.${this.enc(normalized)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async updateUserEmail(userId: string, email: string | null, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        email: email ? email.trim().toLowerCase() : null,
        updated_at_ms: nowMs,
      }),
    });
  }

  async invalidateActivePinResetOtps(userId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(
      `/pin_reset_otps?user_id=eq.${this.enc(userId)}&used_at_ms=is.null`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ used_at_ms: nowMs }),
      }
    );
  }

  async createPinResetOtp(input: {
    id: string;
    userId: string;
    phoneE164: string;
    email: string;
    otpHash: string;
    expiresAtMs: number;
    createdAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/pin_reset_otps', {
      method: 'POST',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        user_id: input.userId,
        phone_e164: input.phoneE164,
        email: input.email.trim().toLowerCase(),
        otp_hash: input.otpHash,
        attempts: 0,
        expires_at_ms: input.expiresAtMs,
        used_at_ms: null,
        reset_completed_at_ms: null,
        created_at_ms: input.createdAtMs,
      }),
    });
  }

  async getLatestUnusedPinResetOtp(phoneE164: string): Promise<PinResetOtpRow | null> {
    const rows = await this.requestJson<PinResetOtpRow[]>(
      `/pin_reset_otps?select=id,user_id,phone_e164,email,otp_hash,attempts,expires_at_ms,used_at_ms,reset_completed_at_ms,created_at_ms&phone_e164=eq.${this.enc(phoneE164)}&used_at_ms=is.null&order=created_at_ms.desc&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async getLatestPinResetOtpCreatedAt(phoneE164: string): Promise<number | null> {
    const rows = await this.requestJson<Array<{ created_at_ms: number }>>(
      `/pin_reset_otps?select=created_at_ms&phone_e164=eq.${this.enc(phoneE164)}&order=created_at_ms.desc&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0]?.created_at_ms ?? null;
  }

  async getPinResetOtpById(otpId: string): Promise<PinResetOtpRow | null> {
    const rows = await this.requestJson<PinResetOtpRow[]>(
      `/pin_reset_otps?select=id,user_id,phone_e164,email,otp_hash,attempts,expires_at_ms,used_at_ms,reset_completed_at_ms,created_at_ms&id=eq.${this.enc(otpId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async incrementPinResetOtpAttempts(
    otpId: string,
    attempts: number,
    invalidateAtMs: number | null
  ): Promise<void> {
    const patch: Record<string, unknown> = { attempts };
    if (invalidateAtMs !== null) {
      patch['used_at_ms'] = invalidateAtMs;
    }
    await this.requestJson<unknown>(`/pin_reset_otps?id=eq.${this.enc(otpId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify(patch),
    });
  }

  async markPinResetOtpUsed(otpId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/pin_reset_otps?id=eq.${this.enc(otpId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({ used_at_ms: nowMs }),
    });
  }

  async markPinResetOtpCompleted(otpId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/pin_reset_otps?id=eq.${this.enc(otpId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({ reset_completed_at_ms: nowMs }),
    });
  }

  async searchPublicUserByPhone(
    requesterId: string,
    phoneE164: string,
    nameFilter?: string
  ): Promise<PublicUserSearchRow | null> {
    const rows = await this.rpc<PublicUserSearchRow[]>('search_public_user_by_phone', {
      p_requester_id: requesterId,
      p_phone_e164: phoneE164,
      p_name_filter: nameFilter ?? null,
    });
    return rows[0] ?? null;
  }

  async getOwnProfileDetail(userId: string): Promise<OwnProfileRow | null> {
    type RawProfileSelect = {
      id: string;
      phone_e164: string;
      email?: string | null;
      user_profiles: OwnProfileRow | OwnProfileRow[] | null;
    };
    let rows: RawProfileSelect[];
    try {
      rows = await this.requestJson<RawProfileSelect[]>(
        `/users?select=id,phone_e164,email,user_profiles(display_name,about_text,avatar_media_id,is_online,last_seen_ms)&id=eq.${this.enc(userId)}&account_status=eq.active&limit=1`,
        { method: 'GET', headers: this.headers() }
      );
    } catch {
      rows = await this.requestJson<RawProfileSelect[]>(
        `/users?select=id,phone_e164,user_profiles(display_name,about_text,avatar_media_id,is_online,last_seen_ms)&id=eq.${this.enc(userId)}&account_status=eq.active&limit=1`,
        { method: 'GET', headers: this.headers() }
      );
    }
    const u = rows[0];
    if (!u) return null;
    const prof = Array.isArray(u.user_profiles) ? u.user_profiles[0] : u.user_profiles;
    if (!prof) {
      const now = Date.now();
      const defaultName = `User ${u.phone_e164.slice(-4)}`;
      const defaultAbout = 'Available on MY CHATTING PRO';
      await this.requestJson<unknown>('/user_profiles?on_conflict=user_id', {
        method: 'POST',
        headers: this.headers({ Prefer: 'resolution=ignore-duplicates,return=minimal' }),
        body: JSON.stringify({
          user_id: u.id,
          display_name: defaultName,
          about_text: defaultAbout,
          is_online: false,
          last_seen_ms: now,
          updated_at_ms: now,
        }),
      }).catch(() => undefined);
      return {
        id: u.id,
        phone_e164: u.phone_e164,
        display_name: defaultName,
        about_text: defaultAbout,
        avatar_media_id: null,
        is_online: false,
        last_seen_ms: now,
        email: u.email ?? null,
      };
    }
    return {
      id: u.id,
      phone_e164: u.phone_e164,
      display_name: prof.display_name,
      about_text: prof.about_text,
      avatar_media_id: prof.avatar_media_id,
      is_online: Boolean(prof.is_online),
      last_seen_ms: prof.last_seen_ms,
      email: u.email ?? null,
    };
  }

  async findCompletedProfileAvatarMedia(mediaId: string, userId: string): Promise<{ id: string } | null> {
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/media_objects?select=id&id=eq.${this.enc(mediaId)}&owner_user_id=eq.${this.enc(userId)}&category=eq.profile&upload_status=eq.completed&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async updateOwnProfile(
    userId: string,
    displayName: string,
    aboutText: string,
    avatarMediaId: string | null,
    nowMs: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/user_profiles?user_id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        display_name: displayName,
        about_text: aboutText,
        avatar_media_id: avatarMediaId,
        updated_at_ms: nowMs,
      }),
    });
  }

  async findActiveUserPinHash(userId: string): Promise<{ pin_hash: string } | null> {
    const rows = await this.requestJson<Array<{ pin_hash: string }>>(
      `/users?select=pin_hash&id=eq.${this.enc(userId)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async listUserMediaPaths(
    userId: string
  ): Promise<Array<{ id: string; storage_path: string; storage_bucket: string }>> {
    return this.requestJson<Array<{ id: string; storage_path: string; storage_bucket: string }>>(
      `/media_objects?select=id,storage_path,storage_bucket&owner_user_id=eq.${this.enc(userId)}`,
      { method: 'GET', headers: this.headers() }
    );
  }

  async deleteUserAccountTx(userId: string, nowMs: number): Promise<void> {
    await this.rpc<null>('delete_user_account_tx', {
      p_user_id: userId,
      p_now_ms: nowMs,
    });
  }

  async listUserConversations(userId: string): Promise<ConversationQueryRow[]> {
    return this.rpc<ConversationQueryRow[]>('list_user_conversations', { p_user_id: userId });
  }

  async listUserPrivateConversations(userId: string): Promise<ConversationQueryRow[]> {
    return this.rpc<ConversationQueryRow[]>('list_user_private_conversations', { p_user_id: userId });
  }

  async isConversationPrivate(conversationId: string): Promise<boolean | null> {
    const rows = await this.requestJson<Array<{ is_private?: boolean }>>(
      `/conversations?select=is_private&id=eq.${this.enc(conversationId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    if (!rows[0]) return null;
    return Boolean(rows[0].is_private);
  }

  async getUserConversationPrivacyState(
    conversationId: string,
    userId: string
  ): Promise<{ isConversationPrivate: boolean; userMovedToPrivate: boolean; deletedAtMs: number | null } | null> {
    const [convRows, ucsRows] = await Promise.all([
      this.requestJson<Array<{ is_private?: boolean }>>(
        `/conversations?select=is_private&id=eq.${this.enc(conversationId)}&limit=1`,
        { method: 'GET', headers: this.headers() }
      ),
      this.requestJson<Array<{ moved_to_private?: boolean; deleted_at_ms?: number | null }>>(
        `/user_conversation_settings?select=moved_to_private,deleted_at_ms&user_id=eq.${this.enc(userId)}&conversation_id=eq.${this.enc(conversationId)}&limit=1`,
        { method: 'GET', headers: this.headers() }
      ),
    ]);
    if (!convRows[0]) return null;
    const ucs = ucsRows[0];
    return {
      isConversationPrivate: Boolean(convRows[0].is_private),
      userMovedToPrivate: Boolean(ucs?.moved_to_private),
      deletedAtMs: ucs?.deleted_at_ms ?? null,
    };
  }

  async getMembersPrivateFlags(conversationId: string, memberIds: string[]): Promise<Record<string, boolean>> {
    const flags: Record<string, boolean> = {};
    if (memberIds.length === 0) return flags;
    const isConvPrivate = await this.isConversationPrivate(conversationId);
    if (isConvPrivate) {
      for (const id of memberIds) {
        flags[id] = true;
      }
      return flags;
    }

    const ucsRows = await this.requestJson<Array<{ user_id: string; moved_to_private?: boolean }>>(
      `/user_conversation_settings?select=user_id,moved_to_private&conversation_id=eq.${this.enc(conversationId)}`,
      { method: 'GET', headers: this.headers() }
    );
    const movedMap = new Map<string, boolean>();
    for (const row of ucsRows) {
      movedMap.set(row.user_id, Boolean(row.moved_to_private));
    }
    for (const id of memberIds) {
      flags[id] = movedMap.get(id) ?? false;
    }
    return flags;
  }

  async findDirectConversationIdByKey(directKey: string): Promise<string | null> {
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/conversations?select=id&direct_key=eq.${this.enc(directKey)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0]?.id ?? null;
  }

  async isActiveUserExists(userId: string): Promise<boolean> {
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/users?select=id&id=eq.${this.enc(userId)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return Boolean(rows[0]);
  }

  async getOrCreateDirectConversation(
    currentUserId: string,
    targetUserId: string,
    newConvId: string,
    directKey: string,
    nowMs: number,
    isPrivate = false
  ): Promise<string> {
    return this.rpc<string>('get_or_create_direct_conversation', {
      p_current_user_id: currentUserId,
      p_target_user_id: targetUserId,
      p_new_conv_id: newConvId,
      p_direct_key: directKey,
      p_now_ms: nowMs,
      p_is_private: isPrivate,
    });
  }

  async getUserPrivatePinState(userId: string): Promise<UserPrivatePinRow | null> {
    const rows = await this.requestJson<UserPrivatePinRow[]>(
      `/users?select=id,pin_hash,failed_login_count,locked_until_ms,account_status,private_pin_hash,private_pin_failed_count,private_pin_locked_until_ms,private_pin_updated_at_ms&id=eq.${this.enc(userId)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async setPrivatePinHash(userId: string, privatePinHash: string, updatedAtMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        private_pin_hash: privatePinHash,
        private_pin_algo: 'pbkdf2_sha512_v1',
        private_pin_failed_count: 0,
        private_pin_locked_until_ms: null,
        private_pin_updated_at_ms: updatedAtMs,
        updated_at_ms: updatedAtMs,
      }),
    });
  }

  async recordFailedPrivatePinAttempt(
    userId: string,
    failedCount: number,
    lockedUntilMs: number | null,
    nowMs: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        private_pin_failed_count: failedCount,
        private_pin_locked_until_ms: lockedUntilMs,
        updated_at_ms: nowMs,
      }),
    });
  }

  async clearPrivatePinLockout(userId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(`/users?id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        private_pin_failed_count: 0,
        private_pin_locked_until_ms: null,
        updated_at_ms: nowMs,
      }),
    });
  }

  async listConversationMemberIds(conversationId: string): Promise<string[]> {
    const rows = await this.requestJson<Array<{ user_id: string }>>(
      `/conversation_members?select=user_id&conversation_id=eq.${this.enc(conversationId)}`,
      { method: 'GET', headers: this.headers() }
    );
    return rows.map((r) => r.user_id);
  }

  async isBlockedBetween(userA: string, userB: string): Promise<boolean> {
    const a = this.enc(userA);
    const b = this.enc(userB);
    const rows = await this.requestJson<Array<{ blocker_id: string }>>(
      `/blocked_users?select=blocker_id&or=(and(blocker_id.eq.${a},blocked_id.eq.${b}),and(blocker_id.eq.${b},blocked_id.eq.${a}))&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return Boolean(rows[0]);
  }

  async listConversationMessages(
    conversationId: string,
    beforeTs: number | null,
    beforeId: string | null,
    limit: number,
    userId: string | null = null
  ): Promise<MessageQueryRow[]> {
    return this.rpc<MessageQueryRow[]>('list_conversation_messages', {
      p_conversation_id: conversationId,
      p_before_ts: beforeTs,
      p_before_id: beforeId,
      p_limit: limit,
      p_user_id: userId,
    });
  }

  async upsertUserConversationSettings(input: {
    userId: string;
    conversationId: string;
    nowMs: number;
    isPinned?: boolean;
    pinnedAtMs?: number | null;
    isArchived?: boolean;
    archivedAtMs?: number | null;
    mutedUntilMs?: number | null;
    customSoundUri?: string | null;
    customSoundLabel?: string | null;
    markedUnread?: boolean;
    clearedAtMs?: number | null;
    deletedAtMs?: number | null;
    movedToPrivate?: boolean;
    movedToPrivateAtMs?: number | null;
  }): Promise<void> {
    const existingRows = await this.requestJson<Array<Record<string, unknown>>>(
      `/user_conversation_settings?user_id=eq.${this.enc(input.userId)}&conversation_id=eq.${this.enc(input.conversationId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    const existing = existingRows[0] ?? {};
    const merged: Record<string, unknown> = {
      user_id: input.userId,
      conversation_id: input.conversationId,
      is_pinned: input.isPinned !== undefined ? input.isPinned : Boolean(existing.is_pinned),
      pinned_at_ms: input.pinnedAtMs !== undefined ? input.pinnedAtMs : (existing.pinned_at_ms ?? null),
      is_archived: input.isArchived !== undefined ? input.isArchived : Boolean(existing.is_archived),
      archived_at_ms:
        input.archivedAtMs !== undefined ? input.archivedAtMs : (existing.archived_at_ms ?? null),
      muted_until_ms:
        input.mutedUntilMs !== undefined ? input.mutedUntilMs : (existing.muted_until_ms ?? null),
      custom_sound_uri:
        input.customSoundUri !== undefined
          ? input.customSoundUri
          : (existing.custom_sound_uri ?? null),
      custom_sound_label:
        input.customSoundLabel !== undefined
          ? input.customSoundLabel
          : (existing.custom_sound_label ?? null),
      marked_unread:
        input.markedUnread !== undefined ? input.markedUnread : Boolean(existing.marked_unread),
      cleared_at_ms:
        input.clearedAtMs !== undefined ? input.clearedAtMs : (existing.cleared_at_ms ?? null),
      deleted_at_ms:
        input.deletedAtMs !== undefined ? input.deletedAtMs : (existing.deleted_at_ms ?? null),
      moved_to_private:
        input.movedToPrivate !== undefined ? input.movedToPrivate : Boolean(existing.moved_to_private),
      moved_to_private_at_ms:
        input.movedToPrivateAtMs !== undefined
          ? input.movedToPrivateAtMs
          : (existing.moved_to_private_at_ms ?? null),
      updated_at_ms: input.nowMs,
    };

    await this.requestJson<unknown>(
      '/user_conversation_settings?on_conflict=user_id,conversation_id',
      {
        method: 'POST',
        headers: this.headers({ Prefer: 'resolution=merge-duplicates,return=minimal' }),
        body: JSON.stringify(merged),
      }
    );

    if (input.markedUnread === false) {
      await this.requestJson<unknown>(
        `/conversation_members?conversation_id=eq.${this.enc(input.conversationId)}&user_id=eq.${this.enc(input.userId)}`,
        {
          method: 'PATCH',
          headers: this.headers({ Prefer: 'return=minimal' }),
          body: JSON.stringify({ unread_count: 0 }),
        }
      );
    }
  }

  async getConversationPeerProfile(
    conversationId: string,
    viewerUserId: string
  ): Promise<(PublicUserSearchRow & { blocked_by_me: boolean; blocked_me: boolean }) | null> {
    const members = await this.listConversationMemberIds(conversationId);
    if (!members.includes(viewerUserId)) return null;
    const peerId = members.find((m) => m !== viewerUserId);
    if (!peerId) return null;

    const users = await this.requestJson<
      Array<{
        id: string;
        account_status: string;
        user_profiles: PublicUserSearchRow | PublicUserSearchRow[] | null;
      }>
    >(
      `/users?select=id,account_status,user_profiles(display_name,about_text,avatar_media_id,is_online,last_seen_ms)&id=eq.${this.enc(peerId)}&account_status=eq.active&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    const u = users[0];
    if (!u) return null;
    const p = Array.isArray(u.user_profiles) ? u.user_profiles[0] : u.user_profiles;
    const blockedByMe = await this.isUserBlockedBy(viewerUserId, peerId);
    const blockedMe = await this.isUserBlockedBy(peerId, viewerUserId);
    return {
      id: peerId,
      display_name: p?.display_name ?? 'MY CHATTING PRO User',
      about_text: blockedMe ? '' : (p?.about_text ?? ''),
      avatar_media_id: blockedMe ? null : (p?.avatar_media_id ?? null),
      is_online: blockedMe ? false : Boolean(p?.is_online),
      last_seen_ms: blockedMe ? null : (p?.last_seen_ms ?? null),
      blocked_by_me: blockedByMe,
      blocked_me: blockedMe,
    };
  }

  async getSingleMessageDetail(messageId: string): Promise<MessageQueryRow | null> {
    const rows = await this.rpc<MessageQueryRow[]>('get_single_message_detail', {
      p_message_id: messageId,
    });
    return rows[0] ?? null;
  }

  async findMessageByClientId(senderId: string, clientMessageId: string): Promise<{ id: string } | null> {
    const rows = await this.requestJson<Array<{ id: string }>>(
      `/messages?select=id&sender_id=eq.${this.enc(senderId)}&client_message_id=eq.${this.enc(clientMessageId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async findCompletedConversationMedia(
    mediaId: string
  ): Promise<{ id: string; owner_user_id: string; conversation_id: string | null } | null> {
    const rows = await this.requestJson<
      Array<{ id: string; owner_user_id: string; conversation_id: string | null }>
    >(
      `/media_objects?select=id,owner_user_id,conversation_id&id=eq.${this.enc(mediaId)}&upload_status=eq.completed&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async sendChatMessageTx(input: {
    messageId: string;
    conversationId: string;
    senderId: string;
    clientMessageId: string;
    messageType: string;
    bodyText: string | null;
    mediaId: string | null;
    replyToMessageId: string | null;
    preview: string;
    recipientIds: string[];
    nowMs: number;
  }): Promise<void> {
    await this.rpc<null>('send_chat_message', {
      p_message_id: input.messageId,
      p_conversation_id: input.conversationId,
      p_sender_id: input.senderId,
      p_client_message_id: input.clientMessageId,
      p_message_type: input.messageType,
      p_body_text: input.bodyText,
      p_media_id: input.mediaId,
      p_reply_to_message_id: input.replyToMessageId,
      p_preview: input.preview,
      p_recipient_ids: input.recipientIds,
      p_now_ms: input.nowMs,
    });
  }

  async markMessageReceiptsTx(
    conversationId: string,
    userId: string,
    messageIds: string[],
    type: 'delivered' | 'read',
    nowMs: number
  ): Promise<void> {
    await this.rpc<null>('mark_message_receipts', {
      p_conversation_id: conversationId,
      p_user_id: userId,
      p_message_ids: messageIds,
      p_type: type,
      p_now_ms: nowMs,
    });
  }

  async findMessageForDelete(
    messageId: string
  ): Promise<{ id: string; conversation_id: string; sender_id: string; media_id: string | null } | null> {
    const rows = await this.requestJson<
      Array<{ id: string; conversation_id: string; sender_id: string; media_id: string | null }>
    >(
      `/messages?select=id,conversation_id,sender_id,media_id&id=eq.${this.enc(messageId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async deleteOwnMessageTx(
    messageId: string,
    conversationId: string,
    mediaId: string | null,
    nowMs: number
  ): Promise<void> {
    await this.rpc<null>('delete_own_message', {
      p_message_id: messageId,
      p_conversation_id: conversationId,
      p_media_id: mediaId,
      p_now_ms: nowMs,
    });
  }

  async hideMessageForUser(userId: string, messageId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>('/message_hidden_for_users?on_conflict=user_id,message_id', {
      method: 'POST',
      headers: this.headers({ Prefer: 'resolution=ignore-duplicates,return=minimal' }),
      body: JSON.stringify({
        user_id: userId,
        message_id: messageId,
        hidden_at_ms: nowMs,
      }),
    });
  }

  async insertMediaObject(input: {
    id: string;
    ownerUserId: string;
    conversationId: string | null;
    category: string;
    storageBucket: string;
    storagePath: string;
    originalFilename: string;
    mimeType: string;
    sizeBytes: number;
    durationMs: number | null;
    width: number | null;
    height: number | null;
    uploadStatus?: 'pending' | 'completed';
    createdAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/media_objects', {
      method: 'POST',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        owner_user_id: input.ownerUserId,
        conversation_id: input.conversationId,
        category: input.category,
        storage_bucket: input.storageBucket,
        storage_path: input.storagePath,
        original_filename: input.originalFilename,
        mime_type: input.mimeType,
        size_bytes: input.sizeBytes,
        duration_ms: input.durationMs,
        width: input.width,
        height: input.height,
        upload_status: input.uploadStatus ?? 'completed',
        created_at_ms: input.createdAtMs,
      }),
    });
  }

  async completeMediaObjectUpload(mediaId: string, sizeBytes: number): Promise<void> {
    await this.requestJson<unknown>(`/media_objects?id=eq.${this.enc(mediaId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        upload_status: 'completed',
        size_bytes: sizeBytes,
      }),
    });
  }

  async deleteMediaObjectRow(mediaId: string): Promise<void> {
    await this.requestJson<unknown>(`/media_objects?id=eq.${this.enc(mediaId)}`, {
      method: 'DELETE',
      headers: this.headers({ Prefer: 'return=minimal' }),
    });
  }

  async findMediaObjectById(mediaId: string): Promise<MediaObjectRow | null> {
    const rows = await this.requestJson<MediaObjectRow[]>(
      `/media_objects?select=id,owner_user_id,conversation_id,category,storage_bucket,storage_path,original_filename,mime_type,size_bytes,upload_status,created_at_ms&id=eq.${this.enc(mediaId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async listExpiredNonProfileMediaObjects(
    cutoffMs: number,
    limit = 100
  ): Promise<Array<{ id: string; storage_bucket: string; storage_path: string }>> {
    const safeLimit = Math.max(1, Math.min(limit, 200));
    return this.requestJson<Array<{ id: string; storage_bucket: string; storage_path: string }>>(
      `/media_objects?select=id,storage_bucket,storage_path&category=neq.profile&created_at_ms=lt.${Math.trunc(cutoffMs)}&order=created_at_ms.asc&limit=${safeLimit}`,
      { method: 'GET', headers: this.headers() }
    );
  }

  async purgeExpiredRetentionData(
    cutoffMs: number,
    purgedMediaIds: string[]
  ): Promise<{ deletedMessages: number; deletedCalls: number; deletedMediaRows: number }> {
    const result = await this.rpc<{
      deletedMessages?: number;
      deletedCalls?: number;
      deletedMediaRows?: number;
    }>('purge_expired_retention_data', {
      p_cutoff_ms: Math.trunc(cutoffMs),
      p_purged_media_ids: purgedMediaIds,
    });
    return {
      deletedMessages: Number(result?.deletedMessages ?? 0),
      deletedCalls: Number(result?.deletedCalls ?? 0),
      deletedMediaRows: Number(result?.deletedMediaRows ?? 0),
    };
  }

  async listUserNonProfileMediaPaths(
    userId: string
  ): Promise<Array<{ id: string; storage_bucket: string; storage_path: string }>> {
    return this.requestJson<Array<{ id: string; storage_bucket: string; storage_path: string }>>(
      `/media_objects?select=id,storage_bucket,storage_path&owner_user_id=eq.${this.enc(userId)}&category=neq.profile`,
      { method: 'GET', headers: this.headers() }
    );
  }

  async wipeAllUserMediaAndChats(
    userId: string,
    purgedMediaIds: string[],
    nowMs: number
  ): Promise<{
    wipedAtMs: number;
    clearedConversations: number;
    deletedCalls: number;
    deletedMediaObjects: number;
  }> {
    const result = await this.rpc<{
      wipedAtMs?: number;
      clearedConversations?: number;
      deletedCalls?: number;
      deletedMediaObjects?: number;
    }>('wipe_all_user_media_and_chats', {
      p_user_id: userId,
      p_purged_media_ids: purgedMediaIds,
      p_now_ms: Math.trunc(nowMs),
    });
    return {
      wipedAtMs: Number(result?.wipedAtMs ?? nowMs),
      clearedConversations: Number(result?.clearedConversations ?? 0),
      deletedCalls: Number(result?.deletedCalls ?? 0),
      deletedMediaObjects: Number(result?.deletedMediaObjects ?? 0),
    };
  }

  async isUserBlockedBy(blockerId: string, blockedId: string): Promise<boolean> {
    const rows = await this.requestJson<Array<{ blocker_id: string }>>(
      `/blocked_users?select=blocker_id&blocker_id=eq.${this.enc(blockerId)}&blocked_id=eq.${this.enc(blockedId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return Boolean(rows[0]);
  }

  async initiateCallTx(input: {
    callId: string;
    conversationId: string;
    callerId: string;
    calleeId: string;
    callType: 'audio' | 'video';
    nowMs: number;
  }): Promise<void> {
    await this.rpc<null>('initiate_call_tx', {
      p_call_id: input.callId,
      p_conversation_id: input.conversationId,
      p_caller_id: input.callerId,
      p_callee_id: input.calleeId,
      p_call_type: input.callType,
      p_now_ms: input.nowMs,
    });
  }

  async isCallParticipant(callId: string, userId: string): Promise<boolean> {
    const rows = await this.requestJson<Array<{ call_id: string }>>(
      `/call_participants?select=call_id&call_id=eq.${this.enc(callId)}&user_id=eq.${this.enc(userId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return Boolean(rows[0]);
  }

  async findCallById(
    callId: string
  ): Promise<{
    id: string;
    status: string;
    started_at_ms: number;
    answered_at_ms: number | null;
    ended_at_ms: number | null;
  } | null> {
    const rows = await this.requestJson<
      Array<{
        id: string;
        status: string;
        started_at_ms: number;
        answered_at_ms: number | null;
        ended_at_ms: number | null;
      }>
    >(
      `/calls?select=id,status,started_at_ms,answered_at_ms,ended_at_ms&id=eq.${this.enc(callId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    return rows[0] ?? null;
  }

  async acceptCallTx(callId: string, userId: string, nowMs: number): Promise<void> {
    const call = await this.findCallById(callId);
    await this.requestJson<unknown>(`/calls?id=eq.${this.enc(callId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        status: 'accepted',
        answered_at_ms: call?.answered_at_ms ?? nowMs,
      }),
    });
    await this.requestJson<unknown>(
      `/call_participants?call_id=eq.${this.enc(callId)}&user_id=eq.${this.enc(userId)}`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ state: 'joined', joined_at_ms: nowMs }),
      }
    );
  }

  async finishCallTx(
    callId: string,
    userId: string,
    nextCallStatus: string,
    participantState: string,
    endedAtMs: number,
    durationSeconds: number
  ): Promise<void> {
    await this.requestJson<unknown>(`/calls?id=eq.${this.enc(callId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        status: nextCallStatus,
        ended_at_ms: endedAtMs,
        duration_seconds: durationSeconds,
      }),
    });
    await this.requestJson<unknown>(
      `/call_participants?call_id=eq.${this.enc(callId)}&user_id=eq.${this.enc(userId)}`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ state: participantState, left_at_ms: endedAtMs }),
      }
    );
  }

  async listCallParticipantIds(callId: string): Promise<string[]> {
    const rows = await this.requestJson<Array<{ user_id: string }>>(
      `/call_participants?select=user_id&call_id=eq.${this.enc(callId)}`,
      { method: 'GET', headers: this.headers() }
    );
    return rows.map((r) => r.user_id);
  }

  async finishActiveCallsBetweenUsers(
    userA: string,
    userB: string,
    nowMs: number
  ): Promise<Array<{ callId: string; conversationId: string; participantIds: string[] }>> {
    const [rowsA, rowsB] = await Promise.all([
      this.requestJson<Array<{ call_id: string }>>(
        `/call_participants?select=call_id&user_id=eq.${this.enc(userA)}`,
        { method: 'GET', headers: this.headers() }
      ),
      this.requestJson<Array<{ call_id: string }>>(
        `/call_participants?select=call_id&user_id=eq.${this.enc(userB)}`,
        { method: 'GET', headers: this.headers() }
      ),
    ]);
    const setB = new Set(rowsB.map((r) => r.call_id));
    const sharedCallIds = Array.from(new Set(rowsA.map((r) => r.call_id).filter((id) => setB.has(id))));
    if (sharedCallIds.length === 0) return [];

    const inList = sharedCallIds.slice(0, 50).map((id) => this.enc(id)).join(',');
    const activeCalls = await this.requestJson<
      Array<{ id: string; conversation_id: string; status: string; answered_at_ms: number | null }>
    >(
      `/calls?select=id,conversation_id,status,answered_at_ms&id=in.(${inList})&status=in.(ringing,accepted)`,
      { method: 'GET', headers: this.headers() }
    );
    if (activeCalls.length === 0) return [];

    const terminated: Array<{ callId: string; conversationId: string; participantIds: string[] }> = [];
    for (const call of activeCalls) {
      const durationSeconds =
        call.answered_at_ms && nowMs > call.answered_at_ms
          ? Math.floor((nowMs - call.answered_at_ms) / 1000)
          : 0;
      const participants = await this.listCallParticipantIds(call.id);
      await this.requestJson<unknown>(`/calls?id=eq.${this.enc(call.id)}`, {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({
          status: 'ended',
          ended_at_ms: nowMs,
          duration_seconds: durationSeconds,
        }),
      });
      await this.requestJson<unknown>(`/call_participants?call_id=eq.${this.enc(call.id)}`, {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ state: 'left', left_at_ms: nowMs }),
      });
      terminated.push({
        callId: call.id,
        conversationId: call.conversation_id,
        participantIds: participants,
      });
    }
    return terminated;
  }

  async listUserCalls(userId: string, filter: string, limit: number): Promise<CallHistoryQueryRow[]> {
    return this.rpc<CallHistoryQueryRow[]>('list_user_calls', {
      p_user_id: userId,
      p_filter: filter,
      p_limit: limit,
    });
  }

  async filterParticipantCallIds(userId: string, callIds: string[]): Promise<string[]> {
    if (callIds.length === 0) return [];
    const inList = callIds.map((id) => this.enc(id)).join(',');
    const rows = await this.requestJson<Array<{ call_id: string }>>(
      `/call_participants?select=call_id&user_id=eq.${this.enc(userId)}&call_id=in.(${inList})`,
      { method: 'GET', headers: this.headers() }
    );
    return rows.map((r) => r.call_id);
  }

  async deleteCallForUser(userId: string, callId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(
      `/call_participants?call_id=eq.${this.enc(callId)}&user_id=eq.${this.enc(userId)}`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ deleted_at_ms: nowMs }),
      }
    );
  }

  async deleteCallsBatchForUser(userId: string, callIds: string[], nowMs: number): Promise<void> {
    if (callIds.length === 0) return;
    const inList = callIds.map((id) => this.enc(id)).join(',');
    await this.requestJson<unknown>(
      `/call_participants?user_id=eq.${this.enc(userId)}&call_id=in.(${inList})`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ deleted_at_ms: nowMs }),
      }
    );
  }

  async clearAllCallsForUser(userId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(
      `/call_participants?user_id=eq.${this.enc(userId)}&deleted_at_ms=is.null`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ deleted_at_ms: nowMs }),
      }
    );
  }

  async listBlockedUsers(userId: string): Promise<BlockedUserRow[]> {
    return this.rpc<BlockedUserRow[]>('list_blocked_users_for_user', { p_user_id: userId });
  }

  async blockUser(blockerId: string, targetUserId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>('/blocked_users?on_conflict=blocker_id,blocked_id', {
      method: 'POST',
      headers: this.headers({ Prefer: 'resolution=ignore-duplicates,return=minimal' }),
      body: JSON.stringify({
        blocker_id: blockerId,
        blocked_id: targetUserId,
        created_at_ms: nowMs,
      }),
    });
  }

  async unblockUser(blockerId: string, targetUserId: string): Promise<void> {
    await this.requestJson<unknown>(
      `/blocked_users?blocker_id=eq.${this.enc(blockerId)}&blocked_id=eq.${this.enc(targetUserId)}`,
      {
        method: 'DELETE',
        headers: this.headers({ Prefer: 'return=minimal' }),
      }
    );
  }

  async insertReport(input: {
    id: string;
    reporterId: string;
    targetUserId: string;
    messageId: string | null;
    reason: string;
    details: string | null;
    createdAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/reports', {
      method: 'POST',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        reporter_id: input.reporterId,
        target_user_id: input.targetUserId,
        message_id: input.messageId,
        reason: input.reason,
        details: input.details,
        status: 'open',
        created_at_ms: input.createdAtMs,
      }),
    });
  }

  async upsertNotificationEndpoint(input: {
    id: string;
    userId: string;
    deviceId: string;
    transport: string;
    endpointUrl: string | null;
    updatedAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/notification_endpoints?on_conflict=user_id,device_id', {
      method: 'POST',
      headers: this.headers({ Prefer: 'resolution=merge-duplicates,return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        user_id: input.userId,
        device_id: input.deviceId,
        transport: input.transport,
        endpoint_url: input.endpointUrl,
        updated_at_ms: input.updatedAtMs,
      }),
    });
  }

  async listNotificationEndpointsForUser(userId: string): Promise<NotificationEndpointRow[]> {
    return this.requestJson<NotificationEndpointRow[]>(
      `/notification_endpoints?select=id,user_id,device_id,transport,endpoint_url,updated_at_ms&user_id=eq.${this.enc(userId)}`,
      { method: 'GET', headers: this.headers() }
    );
  }

  async deleteNotificationEndpoint(userId: string, deviceId: string): Promise<void> {
    await this.requestJson<unknown>(
      `/notification_endpoints?user_id=eq.${this.enc(userId)}&device_id=eq.${this.enc(deviceId)}`,
      {
        method: 'DELETE',
        headers: this.headers({ Prefer: 'return=minimal' }),
      }
    );
  }

  async deleteAllNotificationEndpointsForUser(userId: string): Promise<void> {
    await this.requestJson<unknown>(`/notification_endpoints?user_id=eq.${this.enc(userId)}`, {
      method: 'DELETE',
      headers: this.headers({ Prefer: 'return=minimal' }),
    });
  }

  async updateUserPresence(userId: string, isOnline: boolean, lastSeenMs: number): Promise<void> {
    await this.requestJson<unknown>(`/user_profiles?user_id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        is_online: isOnline,
        last_seen_ms: lastSeenMs,
      }),
    });
  }

  async updateUserApproxLocation(
    userId: string,
    city: string | null,
    country: string | null,
    nowMs: number
  ): Promise<void> {
    if (!city && !country) return;
    const patch: Record<string, unknown> = {
      approx_location_updated_at_ms: nowMs,
    };
    if (country) {
      patch.approx_country = country;
      patch.approx_city = city ?? null;
    } else if (city) {
      patch.approx_city = city;
    }
    await this.requestJson<unknown>(`/user_profiles?user_id=eq.${this.enc(userId)}`, {
      method: 'PATCH',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify(patch),
    });
  }

  async listPresencePeerIds(userId: string): Promise<string[]> {
    const convRows = await this.requestJson<Array<{ conversation_id: string }>>(
      `/conversation_members?select=conversation_id&user_id=eq.${this.enc(userId)}`,
      { method: 'GET', headers: this.headers() }
    );
    const convIds = Array.from(new Set(convRows.map((r) => r.conversation_id))).slice(0, 100);
    if (convIds.length === 0) return [];

    const inList = convIds.map((id) => encodeURIComponent(id)).join(',');
    const [memberRows, blockedRows] = await Promise.all([
      this.requestJson<Array<{ user_id: string }>>(
        `/conversation_members?select=user_id&conversation_id=in.(${inList})&user_id=neq.${this.enc(userId)}`,
        { method: 'GET', headers: this.headers() }
      ),
      this.requestJson<Array<{ blocker_id: string; blocked_id: string }>>(
        `/blocked_users?select=blocker_id,blocked_id&or=(blocker_id.eq.${this.enc(userId)},blocked_id.eq.${this.enc(userId)})`,
        { method: 'GET', headers: this.headers() }
      ),
    ]);

    const blockedPeerIds = new Set<string>();
    for (const row of blockedRows) {
      if (row.blocker_id !== userId) blockedPeerIds.add(row.blocker_id);
      if (row.blocked_id !== userId) blockedPeerIds.add(row.blocked_id);
    }

    const peerIds = new Set<string>();
    for (const row of memberRows) {
      if (row.user_id !== userId && !blockedPeerIds.has(row.user_id)) {
        peerIds.add(row.user_id);
      }
    }
    return Array.from(peerIds);
  }

  async checkConversationPair(
    conversationId: string,
    userId: string,
    targetUserId: string
  ): Promise<boolean> {
    const result = await this.rpc<boolean>('check_conversation_pair', {
      p_conversation_id: conversationId,
      p_user_id: userId,
      p_target_user_id: targetUserId,
    });
    return Boolean(result);
  }

  async getOwnerActivitySnapshot(input: {
    search: string | null;
    statusFilter?: 'all' | 'online' | 'suspended';
    limit: number;
    offset: number;
    last24hCutoff: number;
    nowMs: number;
  }): Promise<OwnerSnapshotDbResult> {
    return this.rpc<OwnerSnapshotDbResult>('get_owner_activity_snapshot', {
      p_search: input.search,
      p_limit: input.limit,
      p_offset: input.offset,
      p_last_24h_cutoff: input.last24hCutoff,
      p_now_ms: input.nowMs,
      p_status_filter: input.statusFilter ?? 'all',
    });
  }

  async findUserModerationTarget(userId: string): Promise<{
    id: string;
    phone_e164: string;
    role: 'user' | 'owner';
    account_status: string;
    display_name: string | null;
  } | null> {
    const rows = await this.requestJson<
      Array<{
        id: string;
        phone_e164: string;
        role: 'user' | 'owner';
        account_status: string;
        user_profiles?: { display_name?: string } | Array<{ display_name?: string }> | null;
      }>
    >(
      `/users?select=id,phone_e164,role,account_status,user_profiles(display_name)&id=eq.${this.enc(userId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    const row = rows[0];
    if (!row) return null;
    const prof = Array.isArray(row.user_profiles) ? row.user_profiles[0] : row.user_profiles;
    return {
      id: row.id,
      phone_e164: row.phone_e164,
      role: row.role,
      account_status: row.account_status,
      display_name: prof?.display_name ?? null,
    };
  }

  async getOwnerReportsSnapshot(input: {
    status: string;
    limit: number;
    offset: number;
  }): Promise<OwnerReportsDbResult> {
    return this.rpc<OwnerReportsDbResult>('get_owner_reports_snapshot', {
      p_status: input.status,
      p_limit: input.limit,
      p_offset: input.offset,
    });
  }

  async getOwnerBannedPhonesSnapshot(input: {
    search: string | null;
    limit: number;
    offset: number;
  }): Promise<OwnerBannedPhonesDbResult> {
    return this.rpc<OwnerBannedPhonesDbResult>('get_owner_banned_phones_snapshot', {
      p_search: input.search,
      p_limit: input.limit,
      p_offset: input.offset,
    });
  }

  async listAllBannedPhones(): Promise<
    Array<{
      phone_e164: string;
      user_id: string | null;
      reason: string | null;
      banned_at_ms: number;
    }>
  > {
    return this.requestJson<
      Array<{
        phone_e164: string;
        user_id: string | null;
        reason: string | null;
        banned_at_ms: number;
      }>
    >('/banned_phones?select=phone_e164,user_id,reason,banned_at_ms&order=banned_at_ms.desc&limit=500', {
      method: 'GET',
      headers: this.headers(),
    });
  }

  async unbanPhoneAndRestoreTx(input: {
    phoneE164?: string | null;
    userId?: string | null;
    nowMs: number;
  }): Promise<{ unbanned_phone_e164: string | null; restored_user_id: string | null; account_status: string } | null> {
    const rows = await this.rpc<
      Array<{ unbanned_phone_e164: string | null; restored_user_id: string | null; account_status: string }>
    >('unban_phone_and_restore_tx', {
      p_phone_e164: input.phoneE164 ?? null,
      p_user_id: input.userId ?? null,
      p_now_ms: input.nowMs,
    });
    return rows[0] ?? null;
  }

  async updateReportStatus(input: {
    reportId: string;
    status: 'open' | 'reviewed' | 'resolved' | 'dismissed';
    adminUserId: string;
    note: string | null;
    nowMs: number;
  }): Promise<boolean> {
    const updated = await this.requestJson<Array<{ id: string }>>(
      `/reports?id=eq.${this.enc(input.reportId)}&select=id`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=representation' }),
        body: JSON.stringify({
          status: input.status,
          resolved_at_ms: input.status === 'open' ? null : input.nowMs,
          resolved_by_user_id: input.status === 'open' ? null : input.adminUserId,
          resolution_note: input.note,
        }),
      }
    );
    return Array.isArray(updated) && updated.length > 0;
  }

  /**
   * Auto-deletes resolved/dismissed reports older than 3 days (72 hours).
   * STRICT PROTECTION: never deletes `open`/`reviewed` reports, and never deletes
   * any report whose target user is currently `suspended` or permanently banned in `banned_phones`.
   */
  async purgeExpiredResolvedReports(nowMs = Date.now()): Promise<number> {
    const cutoffMs = Math.max(0, Math.trunc(nowMs - RESOLVED_REPORT_RETENTION_MS));

    const [suspendedUsers, bannedRows, candidateReports] = await Promise.all([
      this.requestJson<Array<{ id: string }>>(
        '/users?account_status=eq.suspended&select=id&limit=1000',
        { method: 'GET', headers: this.headers() }
      ).catch(() => [] as Array<{ id: string }>),
      this.requestJson<Array<{ user_id: string | null }>>(
        '/banned_phones?user_id=not.is.null&select=user_id&limit=1000',
        { method: 'GET', headers: this.headers() }
      ).catch(() => [] as Array<{ user_id: string | null }>),
      this.requestJson<Array<{ id: string; target_user_id: string }>>(
        `/reports?status=in.(resolved,dismissed)&or=(resolved_at_ms.lte.${cutoffMs},and(resolved_at_ms.is.null,created_at_ms.lte.${cutoffMs}))&select=id,target_user_id&limit=500`,
        { method: 'GET', headers: this.headers() }
      ),
    ]);

    const protectedUserIds = new Set<string>();
    for (const u of suspendedUsers) {
      if (u?.id) protectedUserIds.add(u.id);
    }
    for (const b of bannedRows) {
      if (b?.user_id) protectedUserIds.add(b.user_id);
    }

    const idsToDelete = candidateReports
      .filter((row) => row?.id && !protectedUserIds.has(row.target_user_id))
      .map((row) => row.id);

    if (idsToDelete.length === 0) return 0;

    let deletedCount = 0;
    const chunkSize = 100;
    for (let i = 0; i < idsToDelete.length; i += chunkSize) {
      const chunk = idsToDelete
        .slice(i, i + chunkSize)
        .map((id) => id.replace(/[^a-zA-Z0-9_-]/g, ''))
        .filter(Boolean);
      if (chunk.length === 0) continue;
      const idList = chunk.join(',');
      await this.requestJson<unknown>(
        `/reports?id=in.(${idList})&status=in.(resolved,dismissed)`,
        {
          method: 'DELETE',
          headers: this.headers({ Prefer: 'return=minimal' }),
        }
      );
      deletedCount += chunk.length;
    }
    return deletedCount;
  }

  /**
   * Immediately removes resolved/dismissed reports for a user once the owner restores/unsuspends them.
   * Leaves any still-open/reviewed reports untouched.
   */
  async deleteResolvedReportsForUser(targetUserId: string): Promise<void> {
    const cleanId = targetUserId.trim();
    if (!cleanId) return;
    await this.requestJson<unknown>(
      `/reports?target_user_id=eq.${this.enc(cleanId)}&status=in.(resolved,dismissed)`,
      {
        method: 'DELETE',
        headers: this.headers({ Prefer: 'return=minimal' }),
      }
    );
  }

  async suspendUserAccountTx(input: {
    targetUserId: string;
    bannedByUserId: string;
    reason: string | null;
    reportId: string | null;
    nowMs: number;
  }): Promise<{ user_id: string; phone_e164: string; user_role: string } | null> {
    const rows = await this.rpc<Array<{ user_id: string; phone_e164: string; user_role: string }>>(
      'suspend_user_account_tx',
      {
        p_target_user_id: input.targetUserId,
        p_banned_by_user_id: input.bannedByUserId,
        p_reason: input.reason,
        p_report_id: input.reportId,
        p_now_ms: input.nowMs,
      }
    );
    return rows[0] ?? null;
  }

  async unsuspendUserAccountTx(input: {
    targetUserId: string;
    nowMs: number;
  }): Promise<{ user_id: string; phone_e164: string } | null> {
    const rows = await this.rpc<Array<{ user_id: string; phone_e164: string }>>(
      'unsuspend_user_account_tx',
      {
        p_target_user_id: input.targetUserId,
        p_now_ms: input.nowMs,
      }
    );
    return rows[0] ?? null;
  }

  async listSecurityAlertsForUser(
    userId: string,
    limit = 40
  ): Promise<
    Array<{
      id: string;
      event_type: string;
      outcome: string;
      meta_json: Record<string, unknown> | null;
      created_at_ms: number;
    }>
  > {
    const safeLimit = Math.max(1, Math.min(limit, 100));
    const events = [
      'auth.login',
      'auth.login_pin_changed',
      'auth.login_pin_reset_success',
      'auth.login_wrong_pin',
      'auth.recovery_code_failed',
      'auth.session_revoked',
      'auth.logout_all_devices',
    ].join(',');
    return this.requestJson(
      `/audit_logs?select=id,event_type,outcome,meta_json,created_at_ms&user_id=eq.${this.enc(userId)}&event_type=in.(${events})&order=created_at_ms.desc&limit=${safeLimit}`,
      { method: 'GET', headers: this.headers() }
    );
  }

  async insertAuditLog(input: {
    id: string;
    userId: string | null;
    eventType: string;
    outcome: string;
    ipHash: string | null;
    metaJson: Record<string, string | number | boolean> | null;
    createdAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/audit_logs', {
      method: 'POST',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        user_id: input.userId,
        event_type: input.eventType,
        outcome: input.outcome,
        ip_hash: input.ipHash,
        meta_json: input.metaJson,
        created_at_ms: input.createdAtMs,
      }),
    });
  }

  async getSystemServerOnline(): Promise<{ is_online: boolean; updated_at_ms: number }> {
    const rows = await this.requestJson<Array<{ is_enabled: boolean; updated_at_ms: number }>>(
      `/system_settings?select=is_enabled,updated_at_ms&key=eq.app_server_online&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    const row = rows[0];
    if (!row) {
      return { is_online: true, updated_at_ms: 0 };
    }
    return {
      is_online: Boolean(row.is_enabled),
      updated_at_ms: Number(row.updated_at_ms ?? 0),
    };
  }

  async setSystemServerOnline(
    isOnline: boolean,
    updatedByUserId: string,
    nowMs: number
  ): Promise<{ is_online: boolean; updated_at_ms: number }> {
    await this.requestJson<unknown>('/system_settings?on_conflict=key', {
      method: 'POST',
      headers: this.headers({ Prefer: 'resolution=merge-duplicates,return=minimal' }),
      body: JSON.stringify({
        key: 'app_server_online',
        is_enabled: isOnline,
        updated_by_user_id: updatedByUserId,
        updated_at_ms: nowMs,
      }),
    });
    return { is_online: isOnline, updated_at_ms: nowMs };
  }

  async insertOfficialWarning(input: {
    id: string;
    userId: string;
    warnedByUserId: string | null;
    reportId: string | null;
    message: string;
    createdAtMs: number;
  }): Promise<void> {
    await this.requestJson<unknown>('/official_warnings', {
      method: 'POST',
      headers: this.headers({ Prefer: 'return=minimal' }),
      body: JSON.stringify({
        id: input.id,
        user_id: input.userId,
        warned_by_user_id: input.warnedByUserId,
        report_id: input.reportId,
        message: input.message,
        created_at_ms: input.createdAtMs,
      }),
    });
  }

  async purgeExpiredOfficialWarnings(nowMs = Date.now()): Promise<void> {
    const cutoffMs = Math.max(0, Math.trunc(nowMs - OFFICIAL_WARNING_RETENTION_MS));
    await this.requestJson<unknown>(
      `/official_warnings?or=(and(replied_at_ms.is.null,created_at_ms.lte.${cutoffMs}),replied_at_ms.lte.${cutoffMs})`,
      {
        method: 'DELETE',
        headers: this.headers({ Prefer: 'return=minimal' }),
      }
    );
  }

  async deleteOfficialWarningById(warningId: string): Promise<{ id: string; user_id: string } | null> {
    const rows = await this.requestJson<Array<{ id: string; user_id: string }>>(
      `/official_warnings?id=eq.${this.enc(warningId)}`,
      {
        method: 'DELETE',
        headers: this.headers({ Prefer: 'return=representation' }),
      }
    );
    return rows[0] ?? null;
  }

  async listOfficialWarningsForUser(
    userId: string,
    limit = 100,
    nowMs = Date.now()
  ): Promise<
    Array<{
      id: string;
      user_id: string;
      warned_by_user_id: string | null;
      report_id: string | null;
      message: string;
      created_at_ms: number;
      read_at_ms: number | null;
      reply_text: string | null;
      reply_image_base64: string | null;
      reply_image_mime: string | null;
      replied_at_ms: number | null;
    }>
  > {
    const safeLimit = Math.max(1, Math.min(limit, 200));
    const rows = await this.requestJson<
      Array<{
        id: string;
        user_id: string;
        warned_by_user_id: string | null;
        report_id: string | null;
        message: string;
        created_at_ms: number;
        read_at_ms: number | null;
        reply_text: string | null;
        reply_image_base64: string | null;
        reply_image_mime: string | null;
        replied_at_ms: number | null;
      }>
    >(
      `/official_warnings?select=id,user_id,warned_by_user_id,report_id,message,created_at_ms,read_at_ms,reply_text,reply_image_base64,reply_image_mime,replied_at_ms&user_id=eq.${this.enc(userId)}&order=created_at_ms.desc&limit=${safeLimit}`,
      { method: 'GET', headers: this.headers() }
    );
    return rows.filter((row) => !isOfficialWarningExpired(row, nowMs));
  }

  async markOfficialWarningsReadForUser(userId: string, nowMs: number): Promise<void> {
    await this.requestJson<unknown>(
      `/official_warnings?user_id=eq.${this.enc(userId)}&read_at_ms=is.null`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=minimal' }),
        body: JSON.stringify({ read_at_ms: nowMs }),
      }
    );
  }

  async submitOfficialWarningReply(input: {
    warningId: string;
    userId: string;
    replyText: string | null;
    replyImageBase64: string | null;
    replyImageMime: string | null;
    repliedAtMs: number;
  }): Promise<
    | {
        status: 'ok';
        row: {
          id: string;
          user_id: string;
          message: string;
          created_at_ms: number;
          read_at_ms: number | null;
          reply_text: string | null;
          reply_image_base64: string | null;
          reply_image_mime: string | null;
          replied_at_ms: number | null;
        };
      }
    | { status: 'not_found' }
    | { status: 'already_replied' }
  > {
    const cutoffMs = Math.max(0, Math.trunc(input.repliedAtMs - OFFICIAL_WARNING_RETENTION_MS));
    const updated = await this.requestJson<
      Array<{
        id: string;
        user_id: string;
        message: string;
        created_at_ms: number;
        read_at_ms: number | null;
        reply_text: string | null;
        reply_image_base64: string | null;
        reply_image_mime: string | null;
        replied_at_ms: number | null;
      }>
    >(
      `/official_warnings?id=eq.${this.enc(input.warningId)}&user_id=eq.${this.enc(input.userId)}&replied_at_ms=is.null&created_at_ms=gt.${cutoffMs}`,
      {
        method: 'PATCH',
        headers: this.headers({ Prefer: 'return=representation' }),
        body: JSON.stringify({
          reply_text: input.replyText,
          reply_image_base64: input.replyImageBase64,
          reply_image_mime: input.replyImageMime,
          replied_at_ms: input.repliedAtMs,
          read_at_ms: input.repliedAtMs,
        }),
      }
    );

    if (updated[0]) {
      return { status: 'ok', row: updated[0] };
    }

    const existing = await this.requestJson<
      Array<{ id: string; created_at_ms: number; replied_at_ms: number | null }>
    >(
      `/official_warnings?select=id,created_at_ms,replied_at_ms&id=eq.${this.enc(input.warningId)}&user_id=eq.${this.enc(input.userId)}&limit=1`,
      { method: 'GET', headers: this.headers() }
    );
    if (!existing[0] || isOfficialWarningExpired(existing[0], input.repliedAtMs)) {
      return { status: 'not_found' };
    }
    return { status: 'already_replied' };
  }

  async listAllOfficialWarningsForOwner(
    limit = 100,
    nowMs = Date.now()
  ): Promise<
    Array<{
      id: string;
      user_id: string;
      report_id: string | null;
      message: string;
      created_at_ms: number;
      read_at_ms: number | null;
      reply_text: string | null;
      reply_image_base64: string | null;
      reply_image_mime: string | null;
      replied_at_ms: number | null;
      users?: {
        id: string;
        phone_e164: string | null;
        user_profiles?:
          | { display_name: string | null; avatar_media_id: string | null }
          | Array<{ display_name: string | null; avatar_media_id: string | null }>
          | null;
      } | null;
    }>
  > {
    const safeLimit = Math.max(1, Math.min(limit, 200));
    const rows = await this.requestJson<
      Array<{
        id: string;
        user_id: string;
        report_id: string | null;
        message: string;
        created_at_ms: number;
        read_at_ms: number | null;
        reply_text: string | null;
        reply_image_base64: string | null;
        reply_image_mime: string | null;
        replied_at_ms: number | null;
        users?: {
          id: string;
          phone_e164: string | null;
          user_profiles?:
            | { display_name: string | null; avatar_media_id: string | null }
            | Array<{ display_name: string | null; avatar_media_id: string | null }>
            | null;
        } | null;
      }>
    >(
      `/official_warnings?select=id,user_id,report_id,message,created_at_ms,read_at_ms,reply_text,reply_image_base64,reply_image_mime,replied_at_ms,users(id,phone_e164,user_profiles(display_name,avatar_media_id))&order=created_at_ms.desc&limit=${safeLimit}`,
      { method: 'GET', headers: this.headers() }
    );
    return rows.filter((row) => !isOfficialWarningExpired(row, nowMs));
  }
}

export const OFFICIAL_WARNING_RETENTION_MS = 3 * 24 * 60 * 60 * 1000;
export const RESOLVED_REPORT_RETENTION_MS = 3 * 24 * 60 * 60 * 1000;

export function isOfficialWarningExpired(
  row: { created_at_ms: number; replied_at_ms: number | null },
  nowMs = Date.now()
): boolean {
  const cutoffMs = nowMs - OFFICIAL_WARNING_RETENTION_MS;
  const effectiveTimestampMs =
    row.replied_at_ms !== null && row.replied_at_ms !== undefined
      ? Number(row.replied_at_ms)
      : Number(row.created_at_ms ?? 0);
  return effectiveTimestampMs <= cutoffMs;
}

export function createSupabaseDb(env: Env): SupabaseDatabase {
  return new SupabaseDatabase(env.SUPABASE_URL, env.SUPABASE_SERVICE_ROLE_KEY);
}

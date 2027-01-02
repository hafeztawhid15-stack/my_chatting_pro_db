export type RealtimeEventType =
  | 'connected'
  | 'ping'
  | 'pong'
  | 'sync.resume'
  | 'message.new'
  | 'message.delivered'
  | 'message.read'
  | 'message.deleted'
  | 'typing.start'
  | 'typing.stop'
  | 'presence.update'
  | 'call.invite'
  | 'call.ringing'
  | 'call.accept'
  | 'call.reject'
  | 'call.offer'
  | 'call.answer'
  | 'call.ice'
  | 'call.ice_restart'
  | 'call.end'
  | 'call.missed'
  | 'call.state'
  | 'security.alert'
  | 'safety.block_changed'
  | 'conversation.updated'
  | 'owner.report_new'
  | 'system.maintenance'
  | 'official.warning';

export interface RealtimeEnvelope<T = Record<string, unknown>> {
  eventId: string;
  type: RealtimeEventType;
  timestampMs: number;
  payload: T;
}

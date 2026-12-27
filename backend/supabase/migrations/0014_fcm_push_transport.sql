-- Adds optional Firebase Cloud Messaging (FCM) push transport support to notification_endpoints.
-- Existing 'unified_push' and 'websocket_foreground' transports continue working unchanged.

ALTER TABLE public.notification_endpoints
    DROP CONSTRAINT IF EXISTS notification_endpoints_transport_check;

ALTER TABLE public.notification_endpoints
    ADD CONSTRAINT notification_endpoints_transport_check
    CHECK (transport IN ('unified_push', 'websocket_foreground', 'fcm'));

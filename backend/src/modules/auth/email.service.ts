import { Env } from '../../config/env';
import { ApiError } from '../../middleware/errorHandler';

export interface EmailDeliveryConfig {
  provider: 'brevo' | 'resend';
  apiKey: string;
  fromEmail: string;
  fromName: string;
}

function cleanEnvVal(raw: string | undefined): string {
  return (raw ?? '').trim().replace(/^["']|["']$/g, '').trim();
}

export type EmailConfigStatus =
  | 'brevo-ready'
  | 'resend-ready'
  | 'missing-email-from'
  | 'missing-email-api-key'
  | 'missing-both';

export function getEmailConfigStatus(env: Env): EmailConfigStatus {
  const brevoKey = cleanEnvVal(env.BREVO_API_KEY);
  const resendKey = cleanEnvVal(env.RESEND_API_KEY);
  const explicitFrom = cleanEnvVal(env.EMAIL_FROM);

  if (brevoKey && explicitFrom) return 'brevo-ready';
  if (brevoKey && !explicitFrom) return 'missing-email-from';
  if (resendKey) return 'resend-ready';
  if (explicitFrom) return 'missing-email-api-key';
  return 'missing-both';
}

export function resolveEmailDeliveryConfig(env: Env): EmailDeliveryConfig | null {
  const fromName = cleanEnvVal(env.EMAIL_FROM_NAME) || 'MY CHATTING PRO';
  const brevoKey = cleanEnvVal(env.BREVO_API_KEY);
  const resendKey = cleanEnvVal(env.RESEND_API_KEY);
  const explicitFrom = cleanEnvVal(env.EMAIL_FROM);

  if (brevoKey) {
    if (!explicitFrom) {
      return null;
    }
    return {
      provider: 'brevo',
      apiKey: brevoKey,
      fromEmail: explicitFrom,
      fromName,
    };
  }

  if (resendKey) {
    return {
      provider: 'resend',
      apiKey: resendKey,
      fromEmail: explicitFrom || 'onboarding@resend.dev',
      fromName,
    };
  }

  return null;
}

export function escapeHtml(input: string): string {
  return input
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function buildPinResetEmailHtml(otpCode: string): string {
  const safeOtp = escapeHtml(otpCode);
  return `<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head>
<body style="margin:0;padding:24px;background:#f4f7f6;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#11221e;">
  <div style="max-width:460px;margin:0 auto;background:#ffffff;border-radius:16px;padding:28px;border:1px solid #d9e4e0;">
    <h2 style="margin:0 0 8px;color:#0b7a5c;font-size:20px;">MY CHATTING PRO</h2>
    <p style="margin:0 0 16px;font-size:15px;line-height:1.5;">
      Your 6-digit PIN reset verification code is below.<br/>
      আপনার পিন রিসেট করার ৬-সংখ্যার ওটিপি কোড নিচে দেওয়া হলো:
    </p>
    <div style="text-align:center;background:#eef7f4;border:1px solid #b8e0d2;border-radius:12px;padding:18px;margin:18px 0;">
      <span style="font-size:32px;font-weight:800;letter-spacing:8px;color:#0b7a5c;font-family:monospace;">${safeOtp}</span>
    </div>
    <p style="margin:0 0 10px;font-size:14px;color:#b42318;font-weight:600;">
      ⏳ Valid for 1 minute (60 seconds) only.<br/>
      মেয়াদ সর্বোচ্চ ১ মিনিট (৬০ সেকেন্ড)। এরপরে কাজ করবে না।
    </p>
    <p style="margin:12px 0 0;font-size:12px;color:#5f736d;line-height:1.5;">
      If you did not request a PIN reset, please ignore this email and keep this code private.
    </p>
  </div>
</body>
</html>`;
}

export async function sendPinResetOtpEmail(
  env: Env,
  toEmail: string,
  otpCode: string
): Promise<void> {
  const config = resolveEmailDeliveryConfig(env);
  if (!config) {
    throw new ApiError(
      503,
      'email_not_configured',
      'Email OTP service is not configured yet. Please set BREVO_API_KEY (or RESEND_API_KEY) and EMAIL_FROM in Cloudflare Worker Secrets.'
    );
  }

  const subject = 'MY CHATTING PRO - PIN Reset OTP (1 Minute)';
  const htmlContent = buildPinResetEmailHtml(otpCode);
  const textContent = `MY CHATTING PRO PIN Reset OTP: ${otpCode}\nThis code expires in 1 minute (60 seconds).\nIf you did not request this, ignore this email.`;

  let res: Response;
  try {
    if (config.provider === 'brevo') {
      res = await fetch('https://api.brevo.com/v3/smtp/email', {
        method: 'POST',
        headers: {
          'api-key': config.apiKey,
          'Content-Type': 'application/json',
          Accept: 'application/json',
        },
        body: JSON.stringify({
          sender: { name: config.fromName, email: config.fromEmail },
          to: [{ email: toEmail }],
          subject,
          htmlContent,
          textContent,
        }),
      });
    } else {
      res = await fetch('https://api.resend.com/emails', {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${config.apiKey}`,
          'Content-Type': 'application/json',
          Accept: 'application/json',
        },
        body: JSON.stringify({
          from: `${config.fromName} <${config.fromEmail}>`,
          to: [toEmail],
          subject,
          html: htmlContent,
          text: textContent,
        }),
      });
    }
  } catch {
    throw new ApiError(502, 'email_send_failed', 'Failed to reach email delivery service.');
  }

  if (!res.ok) {
    // Do not log API keys or OTP codes; log only HTTP status and provider
    console.error(`[email.service] Failed via ${config.provider}, status=${res.status}`);
    throw new ApiError(502, 'email_send_failed', 'Failed to send verification email.');
  }
}

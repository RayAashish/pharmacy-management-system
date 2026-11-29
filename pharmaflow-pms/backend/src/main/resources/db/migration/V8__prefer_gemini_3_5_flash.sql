-- Prefer fast, stable gemini-3.5-flash across tenants while keeping 3.8/3-preview/3.1-lite in automatic fallback order
ALTER TABLE tenant_ai_settings
    ALTER COLUMN preferred_vision_model SET DEFAULT 'gemini-3.5-flash';

UPDATE tenant_ai_settings
SET preferred_vision_model = 'gemini-3.5-flash',
    updated_at = NOW()
WHERE preferred_vision_model IN ('gemini-2.5-flash', 'gemini-2.5-flash-lite', 'gemini-3.8-flash');

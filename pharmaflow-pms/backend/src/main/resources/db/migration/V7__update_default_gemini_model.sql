-- Update default vision model from retired gemini-2.5-flash to gemini-3.8-flash for new/existing tenants
ALTER TABLE tenant_ai_settings
    ALTER COLUMN preferred_vision_model SET DEFAULT 'gemini-3.8-flash';

UPDATE tenant_ai_settings
SET preferred_vision_model = 'gemini-3.8-flash',
    updated_at = NOW()
WHERE preferred_vision_model IN ('gemini-2.5-flash', 'gemini-2.5-flash-lite');

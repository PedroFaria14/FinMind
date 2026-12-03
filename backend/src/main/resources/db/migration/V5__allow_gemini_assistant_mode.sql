-- Preserve V1-V4 and existing commands. GEMINI fits the existing VARCHAR(6).
ALTER TABLE lumora.assistant_commands DROP CONSTRAINT assistant_commands_mode_check;
ALTER TABLE lumora.assistant_commands ADD CONSTRAINT assistant_commands_mode_check
    CHECK (mode IN ('MOCK', 'OPENAI', 'GEMINI'));

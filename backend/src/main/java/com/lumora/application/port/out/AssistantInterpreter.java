package com.lumora.application.port.out;

import com.lumora.domain.assistant.AssistantIntent;

/** Has no identity, financial writer, repository or confirmation capability. */
public interface AssistantInterpreter {
    AssistantIntent interpret(String message);
}

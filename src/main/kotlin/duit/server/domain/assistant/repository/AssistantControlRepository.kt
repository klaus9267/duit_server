package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantControl
import org.springframework.data.jpa.repository.JpaRepository

interface AssistantControlRepository : JpaRepository<AssistantControl, String>

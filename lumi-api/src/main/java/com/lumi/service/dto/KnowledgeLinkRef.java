package com.lumi.service.dto;

import java.io.Serializable;

/**
 * Compact reference to a linked {@link com.lumi.domain.KnowledgeNode}.
 */
public record KnowledgeLinkRef(Long id, String title) implements Serializable {}

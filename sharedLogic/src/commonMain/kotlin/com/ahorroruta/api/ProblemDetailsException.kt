package com.ahorroruta.api

import kotlinx.serialization.Serializable

@Serializable
data class ProblemDetailsDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val instance: String? = null,
    val code: String? = null
)

class ProblemDetailsException(
    val problem: ProblemDetailsDto,
    val httpStatusCode: Int
) : Exception(problem.detail ?: problem.title ?: "HTTP $httpStatusCode Error (${problem.code})")

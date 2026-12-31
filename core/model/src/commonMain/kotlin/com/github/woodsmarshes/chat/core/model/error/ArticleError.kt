package com.github.woodsmarshes.chat.core.model.error

import kotlinx.serialization.Serializable

@Serializable
sealed interface ArticleError : DomainError {
    @Serializable data object NotFound : ArticleError

    @Serializable data object PermissionDenied : ArticleError

    /** The article stayed in trash past its retention window and can no longer be restored. */
    @Serializable data object TrashExpired : ArticleError

    @Serializable data object AnnotationRateLimit : ArticleError

    @Serializable data object InvalidAnnotation : ArticleError

    @Serializable data object InvalidSpace : ArticleError

    @Serializable data object InvalidBranchName : ArticleError

    @Serializable data object RevisionConflict : ArticleError

    @Serializable data object OperationFailed : ArticleError

    @Serializable data class Unknown(
        override val message: String? = null,
    ) : ArticleError
}

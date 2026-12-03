package com.github.woodsmarshes.chat.feature.articleeditor.di

import com.github.woodsmarshes.chat.feature.articleeditor.ui.ArticleEditorViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import kotlin.uuid.Uuid

val articleEditorModule =
    module {
        viewModel { (articleId: Uuid?, invitedRoom: String?) ->
            ArticleEditorViewModel(
                articleRepository = get(),
                userRepository = get(),
                authRepository = get(),
                articleId = articleId,
                invitedRoom = invitedRoom,
            )
        }
    }

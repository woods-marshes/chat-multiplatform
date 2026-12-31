package com.github.woodsmarshes.chat.app.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import com.github.woodsmarshes.chat.feature.article.navigation.ArticleDetailNavKey
import com.github.woodsmarshes.chat.feature.article.navigation.ArticleListNavKey
import com.github.woodsmarshes.chat.feature.article.navigation.ArticleSpaceNavKey
import com.github.woodsmarshes.chat.feature.article.navigation.ArticleTrashNavKey
import com.github.woodsmarshes.chat.feature.articleeditor.navigation.ArticleEditorNavKey
import com.github.woodsmarshes.chat.feature.chat.navigation.ChatNavKey
import com.github.woodsmarshes.chat.feature.contacts.navigation.ContactsNavKey
import com.github.woodsmarshes.chat.feature.conversations.navigation.ChatGroupInfoNavKey
import com.github.woodsmarshes.chat.feature.conversations.navigation.ConversationsNavKey
import com.github.woodsmarshes.chat.feature.conversations.navigation.GroupInfoNavKey
import com.github.woodsmarshes.chat.feature.profile.navigation.ChatProfileNavKey
import com.github.woodsmarshes.chat.feature.profile.navigation.ProfileNavKey
import com.github.woodsmarshes.chat.feature.search.navigation.SearchNavKey
import com.github.woodsmarshes.chat.feature.settings.navigation.ChatEditProfileNavKey
import com.github.woodsmarshes.chat.feature.settings.navigation.EditProfileNavKey
import com.github.woodsmarshes.chat.feature.settings.navigation.OpenSourceLicensesNavKey
import com.github.woodsmarshes.chat.feature.settings.navigation.SettingsDetailNavKey
import com.github.woodsmarshes.chat.feature.settings.navigation.SettingsNavKey
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

val navConfiguration =
    SavedStateConfiguration {
        serializersModule =
            SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(ConversationsNavKey::class)
                    subclass(ContactsNavKey::class)
                    subclass(SettingsNavKey::class)
                    subclass(SettingsDetailNavKey::class)
                    subclass(OpenSourceLicensesNavKey::class)
                    subclass(EditProfileNavKey::class)
                    subclass(ChatEditProfileNavKey::class)
                    subclass(ChatNavKey::class)
                    subclass(GroupInfoNavKey::class)
                    subclass(ChatGroupInfoNavKey::class)
                    subclass(ProfileNavKey::class)
                    subclass(ChatProfileNavKey::class)
                    subclass(SearchNavKey::class)
                    subclass(ArticleListNavKey::class)
                    subclass(ArticleSpaceNavKey::class)
                    subclass(ArticleDetailNavKey::class)
                    subclass(ArticleTrashNavKey::class)
                    subclass(ArticleEditorNavKey::class)
                }
            }
    }

package com.github.woodsmarshes.chat.di

import com.github.woodsmarshes.chat.repository.AdminAuditLogDataSourceImpl
import com.github.woodsmarshes.chat.repository.AdminAuditLogRepository
import com.github.woodsmarshes.chat.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import com.github.woodsmarshes.chat.repository.ArticleRepository
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.repository.AuthSessionRepository
import com.github.woodsmarshes.chat.repository.AuthSessionSourceImpl
import com.github.woodsmarshes.chat.repository.ContactRepository
import com.github.woodsmarshes.chat.repository.ContactRequestRepository
import com.github.woodsmarshes.chat.repository.ContactRequestSourceImpl
import com.github.woodsmarshes.chat.repository.ContactSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationDataSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationParticipantDataSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationParticipantRepository
import com.github.woodsmarshes.chat.repository.ConversationRepository
import com.github.woodsmarshes.chat.repository.GroupJoinRequestRepository
import com.github.woodsmarshes.chat.repository.GroupJoinRequestSourceImpl
import com.github.woodsmarshes.chat.repository.GroupProfileDataSourceImpl
import com.github.woodsmarshes.chat.repository.GroupProfileRepository
import com.github.woodsmarshes.chat.repository.MessageDataSourceImpl
import com.github.woodsmarshes.chat.repository.MessageRepository
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.repository.PrivateFileSourceImpl
import com.github.woodsmarshes.chat.repository.SyncDataSourceImpl
import com.github.woodsmarshes.chat.repository.SyncRepository
import com.github.woodsmarshes.chat.repository.UserDataSourceImpl
import com.github.woodsmarshes.chat.repository.UserRepository
import com.github.woodsmarshes.chat.repository.UserSettingDataSourceImpl
import com.github.woodsmarshes.chat.repository.UserSettingRepository
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val repositoryModule =
    module {
        single<SyncRepository> { SyncDataSourceImpl() }

        singleOf(::UserDataSourceImpl) {
            bind<UserRepository>()
        }

        singleOf(::ConversationDataSourceImpl) {
            bind<ConversationRepository>()
        }

        singleOf(::MessageDataSourceImpl) {
            bind<MessageRepository>()
        }

        singleOf(::UserSettingDataSourceImpl) {
            bind<UserSettingRepository>()
        }

        singleOf(::GroupProfileDataSourceImpl) {
            bind<GroupProfileRepository>()
        }

        singleOf(::ConversationParticipantDataSourceImpl) {
            bind<ConversationParticipantRepository>()
        }

        singleOf(::ContactSourceImpl) {
            bind<ContactRepository>()
        }

        singleOf(::GroupJoinRequestSourceImpl) {
            bind<GroupJoinRequestRepository>()
        }

        singleOf(::ContactRequestSourceImpl) {
            bind<ContactRequestRepository>()
        }

        singleOf(::ArticleSpaceRepository)
        singleOf(::ArticleAnnotationRepository)
        singleOf(::ArticleImageReferenceRepository)
        singleOf(::ArticleTrashRepository)
        singleOf(::ArticleDataSourceImpl) {
            bind<ArticleRepository>()
        }

        singleOf(::PrivateFileSourceImpl) {
            bind<PrivateFileRepository>()
        }

        singleOf(::AuthSessionSourceImpl) {
            bind<AuthSessionRepository>()
        }

        singleOf(::AdminAuditLogDataSourceImpl) {
            bind<AdminAuditLogRepository>()
        }
    }

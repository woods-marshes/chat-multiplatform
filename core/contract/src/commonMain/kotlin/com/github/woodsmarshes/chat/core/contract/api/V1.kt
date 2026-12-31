package com.github.woodsmarshes.chat.core.contract.api

import com.github.woodsmarshes.chat.core.contract.dto.events.SyncScope
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.RequestStatus
import com.github.woodsmarshes.chat.core.model.RequestType
import com.github.woodsmarshes.chat.core.model.UserRole
import io.ktor.resources.Resource
import kotlin.uuid.Uuid

@Resource("/v1")
class V1 {
    @Resource("/auth")
    class Auth(
        val parent: V1 = V1(),
    ) {
        @Resource("/register")
        class Register(
            val parent: Auth = Auth(),
        )

        @Resource("/login")
        class Login(
            val parent: Auth = Auth(),
        )

        @Resource("/refresh")
        class Refresh(
            val parent: Auth = Auth(),
        )

        @Resource("/verify")
        class Verify(
            val parent: Auth = Auth(),
        )

        @Resource("/logout")
        class Logout(
            val parent: Auth = Auth(),
        )

        @Resource("/oidc")
        class Oidc(
            val parent: Auth = Auth(),
        ) {
            @Resource("/providers")
            class Providers(
                val parent: Oidc = Oidc(),
            )

            @Resource("/start/{providerId}")
            class Start(
                val parent: Oidc = Oidc(),
                val providerId: String,
            )

            @Resource("/browser/{attemptId}")
            class Browser(
                val parent: Oidc = Oidc(),
                val attemptId: String,
            )

            @Resource("/redeem")
            class Redeem(
                val parent: Oidc = Oidc(),
            )
        }
    }

    @Resource("/users")
    class Users(
        val parent: V1 = V1(),
    ) {
        // GET: 搜索用户 (USER_SEARCH)
        // GET /v1/users?keyword=abc
        @Resource("/search")
        class Search(
            val parent: Users = Users(),
            val keyword: String,
        )

        // GET /v1/users/check?email=xxx&username=xxx (检查存在)
        @Resource("/check")
        class Check(
            val parent: Users = Users(),
            val email: String? = null,
            val username: String? = null,
        )

        // GET /v1/users/{id}
        @Resource("/{id}")
        class Id(
            val parent: Users = Users(),
            val id: Uuid,
        ) {
            @Resource("/role")
            class Role(
                val parent: Id,
            )
        }

        // GET /v1/users/me (获取自己资料)
        @Resource("/me")
        class Me(
            val parent: Users = Users(),
        ) {
            @Resource("/settings")
            class Settings(
                val parent: Me = Me(),
            )

            // 获取我的所有会话列表
            // GET /v1/users/me/conversations
            @Resource("/conversations")
            class Conversations(
                val parent: Me = Me(),
            )

            // 获取与我有关的加群申请
            // GET /v1/users/me/group-requests
            @Resource("/group-requests")
            class GroupRequests(
                val parent: Me = Me(),
                val status: RequestStatus? = null,
            ) {
                // GET /v1/users/me/group-requests/incoming
                // 获取“我管理的群”收到的申请 (我是管理员/群主)
                @Resource("/incoming")
                class IncomingGroupRequests(
                    val parent: GroupRequests = GroupRequests(),
                )

                // GET /v1/users/me/group-requests/sent
                // 获取“我发出的”加群申请 (我是申请人)
                @Resource("/sent")
                class SentGroupRequests(
                    val parent: GroupRequests = GroupRequests(),
                )
            }

            // GET /v1/users/me/sessions — my login sessions (devices)
            // DELETE /v1/users/me/sessions/{sessionId} — revoke one
            // POST /v1/users/me/sessions/revoke-others — revoke all except current
            @Resource("/sessions")
            class Sessions(
                val parent: Me = Me(),
            ) {
                @Resource("/{sessionId}")
                class SessionId(
                    val parent: Sessions,
                    val sessionId: Uuid,
                )

                @Resource("/revoke-others")
                class RevokeOthers(
                    val parent: Sessions,
                )
            }
        }
    }

    @Resource("/conversations")
    class Conversations(
        val parent: V1 = V1(),
    ) {
        @Resource("/search")
        class Search(
            val parent: Conversations = Conversations(),
            val keyword: String,
        )

        // GET /v1/conversations/check?handle=xxx
        @Resource("/check")
        class Check(
            val parent: Conversations = Conversations(),
            val handle: String,
        )

        // GET /v1/conversations/{id}
        // DELETE /v1/conversations/{id}
        @Resource("/{id}")
        class Id(
            val parent: Conversations = Conversations(),
            val id: Uuid,
        ) {
            // POST /v1/conversations/{id}/invite-users (批量邀请)
            @Resource("/invite-users")
            class InviteUsers(
                val parent: Id,
            )
            // POST /v1/conversations/{id}/invite (邀请)

            @Resource("/invite")
            class Invite(
                val parent: Id,
            )

            // GET /v1/conversations/{id}/participants
            @Resource("/participants")
            class Participants(
                val parent: Id,
            )

            // POST /v1/conversations/{id}/join (加入)
            @Resource("/join")
            class Join(
                val parent: Id,
            )

            // POST /v1/conversations/{id}/leave
            @Resource("/leave")
            class Leave(
                val parent: Id,
            )

            // PUT /v1/conversations/{id}/settings (更新设置/置顶/免打扰)
            @Resource("/settings")
            class Settings(
                val parent: Id,
            ) {
                // 群设置 (仅群组可用)
                @Resource("/group")
                class Group(
                    val parent: Settings,
                )

                // 个人设置 (个人会话设置，如置顶、免打扰等)
                @Resource("/personal")
                class Personal(
                    val parent: Settings,
                )
            }

            // GET /v1/conversations/{id}/messages?limit=20&beforeId=xxx
            @Resource("/messages")
            class Messages(
                val parent: Id,
                val limit: Int = 20,
                val beforeId: Uuid? = null,
            ) {
                @Resource("/search")
                class Search(
                    val parent: Messages,
                    val keyword: String,
                )
            }

            // 更新已读状态
            // POST /v1/conversations/{id}/read
            @Resource("/read")
            class Read(
                val parent: Id,
            )

            // GET /v1/conversations/{id}/requests (获取该群的申请列表)
            // POST /v1/conversations/{id}/requests (处理申请: 审批/拒绝)
            @Resource("/requests")
            class Requests(
                val parent: Id,
                val status: RequestStatus? = RequestStatus.PENDING,
                val page: Int = 1,
                val limit: Int = 20,
            )
        }
    }

    @Resource("/contacts")
    class Contacts(
        val parent: V1 = V1(),
    ) {
        // GET /v1/contacts (列表)
        // POST /v1/contacts (发送请求)
        // DELETE /v1/contacts/{id} (删除/拉黑)
        @Resource("/{id}")
        class Id(
            val parent: Contacts = Contacts(),
            val id: Uuid,
        ) {
            @Resource("/block")
            class Block(
                val parent: Id,
            )

            @Resource("/unblock")
            class Unblock(
                val parent: Id,
            )

            @Resource("/update")
            class Update(
                val parent: Id,
            )
        }

        // GET /v1/contacts/requests (获取好友请求列表)
        @Resource("/requests")
        class Requests(
            val parent: Contacts = Contacts(),
            val type: RequestType? = null,
        ) {
            // POST /v1/contacts/requests/{requestId}/action
            @Resource("/{contactRequestId}")
            class Id(
                val parent: Requests,
                val contactRequestId: Uuid,
            )
        }
    }

    @Resource("/article-bookmarks")
    class ArticleBookmarks(
        val parent: V1 = V1(),
    )

    @Resource("/article-share-conversations")
    class ArticleShareConversations(
        val parent: V1 = V1(),
    )

    @Resource("/annotations")
    class Annotations(
        val parent: V1 = V1(),
        val articleId: Uuid,
        val revisionId: Uuid,
        val spaceId: Uuid? = null,
        val entryId: Uuid? = null,
        val releaseId: Uuid? = null,
        val review: Boolean = false,
        val before: Uuid? = null,
    ) {
        @Resource("/{threadId}/replies")
        class Replies(
            val parent: Annotations,
            val threadId: Uuid,
            val beforeMessage: Uuid? = null,
        )
    }

    @Resource("/spaces")
    class Spaces(
        val parent: V1 = V1(),
    ) {
        @Resource("/mine")
        class Mine(
            val parent: Spaces = Spaces(),
        )

        @Resource("/{id}")
        class Id(
            val parent: Spaces = Spaces(),
            val id: Uuid,
        ) {
            @Resource("/release/{releaseId}")
            class Release(
                val parent: Id,
                val releaseId: Uuid,
            )

            @Resource("/workspace")
            class Workspace(
                val parent: Id,
            )

            @Resource("/draft")
            class Draft(
                val parent: Id,
            ) {
                @Resource("/chapters/{entryId}")
                class Chapter(
                    val parent: Draft,
                    val entryId: Uuid,
                )
            }

            @Resource("/members")
            class Members(
                val parent: Id,
            )

            @Resource("/choices")
            class Choices(
                val parent: Id,
            )

            @Resource("/review")
            class Review(
                val parent: Id,
            ) {
                @Resource("/{releaseId}")
                class Decision(
                    val parent: Review,
                    val releaseId: Uuid,
                )
            }

            @Resource("/publish/{releaseId}")
            class Publish(
                val parent: Id,
                val releaseId: Uuid,
            )

            @Resource("/chapters/{entryId}")
            class Chapter(
                val parent: Id,
                val entryId: Uuid,
                val releaseId: Uuid? = null,
            )

            @Resource("/restricted")
            class Restricted(
                val parent: Id,
            ) {
                @Resource("/release/{releaseId}")
                class Release(
                    val parent: Restricted,
                    val releaseId: Uuid,
                )

                @Resource("/chapters/{entryId}")
                class Chapter(
                    val parent: Restricted,
                    val entryId: Uuid,
                    val releaseId: Uuid? = null,
                )
            }
        }
    }

    @Resource("/article-feed")
    class ArticleFeed(
        val parent: V1 = V1(),
        val beforeTime: String? = null,
        val beforeId: Uuid? = null,
        val tag: String? = null,
        val standalone: Boolean? = null,
    )

    @Resource("/articles")
    class Articles(
        val parent: V1 = V1(),
        val beforeId: Uuid? = null,
        val limit: Int = 50,
        val authorId: Uuid? = null,
    ) {
        @Resource("/{id}")
        class Id(
            val parent: Articles = Articles(),
            val id: Uuid,
        )

        @Resource("/{id}/publish")
        class Publish(
            val parent: Articles = Articles(),
            val id: Uuid,
        )

        @Resource("/{id}/branches")
        class Branches(
            val parent: Articles = Articles(),
            val id: Uuid,
        )

        @Resource("/{id}/revisions/{revisionId}")
        class Revision(
            val parent: Articles = Articles(),
            val id: Uuid,
            val revisionId: Uuid,
        )

        @Resource("/{id}/tags")
        class Tags(
            val parent: Articles = Articles(),
            val id: Uuid,
        )

        @Resource("/create-blank")
        class CreateBlank(
            val parent: Articles = Articles(),
        )

        @Resource("/trash")
        class Trash(
            val parent: Articles = Articles(),
            val beforeDeletedAt: String? = null,
            val beforeId: Uuid? = null,
            val limit: Int = 50,
        ) {
            @Resource("/{id}")
            class Id(
                val parent: Trash = Trash(),
                val id: Uuid,
            ) {
                @Resource("/restore")
                class Restore(
                    val parent: Id,
                )
            }
        }

        @Resource("/my")
        class My(
            val parent: Articles = Articles(),
        ) {
            @Resource("/{id}")
            class Id(
                val parent: My = My(),
                val id: Uuid,
            )
        }
    }

    @Resource("/files")
    class Files(
        val parent: V1 = V1(),
    ) {
        @Resource("/upload")
        class Upload(
            val parent: Files = Files(),
            val type: FileType,
        )

        @Resource("/article-image")
        class ArticleImage(
            val parent: Files = Files(),
        )

        // POST /v1/files/avatar?target=USER
        // POST /v1/files/avatar?target=GROUP&targetId=xxx
        @Resource("/avatar")
        class Avatar(
            val parent: Files = Files(),
            // true=群头像, false=用户头像
            val isGroup: Boolean,
            // 如果是 GROUP，则必填
            val targetId: Uuid? = null,
        )

        // GET /v1/files/content/{fileName}?conversationId=xxx&variant=preview
        // POST /v1/files/content/{fileName}/ticket?conversationId=xxx&variant=preview
        @Resource("/content/{fileName}")
        class Content(
            val parent: Files = Files(),
            val fileName: String,
        ) {
            @Resource("/ticket")
            class Ticket(
                val parent: Content,
                val conversationId: Uuid,
                val variant: String? = null,
            )
        }

        // GET /v1/files/play/{fileName}?conversationId=xxx&variant=preview&ticket=xxx
        @Resource("/play/{fileName}")
        class Play(
            val parent: Files = Files(),
            val fileName: String,
            val conversationId: Uuid,
            val variant: String? = null,
            val ticket: String,
        )
    }

    @Resource("/sync")
    class Sync(
        val parent: V1 = V1(),
    ) {
        @Resource("/heads")
        class Heads(
            val parent: Sync = Sync(),
        )

        @Resource("/changes")
        class Changes(
            val parent: Sync = Sync(),
            val scope: SyncScope,
            val id: Uuid,
            val afterRevision: Long,
            val limit: Int = 100,
        )

        @Resource("/snapshot")
        class Snapshot(
            val parent: Sync = Sync(),
            val scope: SyncScope,
            val id: Uuid,
            val limit: Int = 100,
        )
    }

    @Resource("/admin")
    class Admin(
        val parent: V1 = V1(),
    ) {
        @Resource("/users")
        class Users(
            val parent: Admin = Admin(),
            val keyword: String? = null,
            val role: UserRole? = null,
            val banned: Boolean? = null,
            val page: Int = 1,
            val limit: Int = 20,
        ) {
            @Resource("/{id}")
            class Id(
                val parent: Users,
                val id: Uuid,
            ) {
                @Resource("/ban")
                class Ban(
                    val parent: Id,
                )

                @Resource("/role")
                class Role(
                    val parent: Id,
                )

                @Resource("/sessions")
                class Sessions(
                    val parent: Id,
                ) {
                    @Resource("/revoke-all")
                    class RevokeAll(
                        val parent: Sessions,
                    )
                }

                @Resource("/reset-password")
                class ResetPassword(
                    val parent: Id,
                )
            }
        }

        // GET /v1/admin/conversations?type=&page=&limit= — all conversations incl. deleted
        // GET /v1/admin/conversations/{id} — detail with participants
        // DELETE /v1/admin/conversations/{id} — soft delete (syncs clients)
        // GET /v1/admin/conversations/{id}/messages?beforeId=&limit= — cursor-paged history (incl. revoked)
        @Resource("/conversations")
        class Conversations(
            val parent: Admin = Admin(),
            val type: ConversationType? = null,
            val page: Int = 1,
            val limit: Int = 20,
        ) {
            @Resource("/{id}")
            class Id(
                val parent: Conversations,
                val id: Uuid,
            ) {
                @Resource("/messages")
                class Messages(
                    val parent: Id,
                    val beforeId: Uuid? = null,
                    val limit: Int = 50,
                )
            }
        }

        // POST /v1/admin/messages/{id}/revoke — moderator revoke (blanks content, syncs clients)
        @Resource("/messages")
        class Messages(
            val parent: Admin = Admin(),
        ) {
            @Resource("/{id}")
            class Id(
                val parent: Messages,
                val id: Uuid,
            ) {
                @Resource("/revoke")
                class Revoke(
                    val parent: Id,
                )
            }
        }

        // GET /v1/admin/stats — platform-wide counters
        @Resource("/stats")
        class Stats(
            val parent: Admin = Admin(),
        )

        // GET /v1/admin/audit-logs?limit= — admin.audit channel (dedicated buffer)
        @Resource("/audit-logs")
        class AuditLogs(
            val parent: Admin = Admin(),
            val limit: Int = 100,
        )

        // GET /v1/admin/logs?level=&limit= — recent WARN+ log entries (in-memory ring buffer)
        @Resource("/logs")
        class Logs(
            val parent: Admin = Admin(),
            val level: String? = null,
            val limit: Int = 100,
        )
    }
}

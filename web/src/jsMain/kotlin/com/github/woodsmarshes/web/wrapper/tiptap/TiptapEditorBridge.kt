@file:JsModule("./tiptap-editor-bridge.umd.js")
@file:JsNonModule

package com.github.woodsmarshes.web.wrapper.tiptap

import react.FC
import react.Props
import react.ReactElement
import kotlin.js.Promise

external interface TiptapEditorBridgeProps : Props {
    var onMainRoomChanged: (String) -> Unit
    var onSaveReady: (((String, Boolean, (String?) -> Unit) -> Unit)?) -> Unit
    var title: String
    var onTitleChange: (String) -> Unit
    var content: dynamic
    var recoveryActor: String?
    var offlineEntry: Boolean
    var recoveryInstance: String?
    var collabUrl: String?
    var roomId: String?
    var token: String?
    var imageUploadUrl: String?
    var userInfo: dynamic // JS object with name and color
}

@JsName("TiptapEditorBridge")
external val TiptapEditorBridge: FC<TiptapEditorBridgeProps>

/**
 * Renders a Tiptap JSON document as a React element without an editor instance.
 * The implementation lives in the tiptap-bridge UMD bundle, which uses
 * @tiptap/static-renderer/pm/react renderToReactElement with the editor's extension list.
 *
 * @param json Tiptap JSON document (from editor.getJSON(), parsed into dynamic on the Kotlin side)
 */
@JsName("renderArticleContent")
external fun renderArticleContent(json: dynamic): ReactElement<Props>

external interface AnnotatedArticleProps : Props {
    var contentJson: String
    var annotationJson: String?
    var onCommand: (String) -> Promise<Boolean>
}

@JsName("AnnotatedArticle")
external val AnnotatedArticle: FC<AnnotatedArticleProps>

external fun articleText(key: String): String

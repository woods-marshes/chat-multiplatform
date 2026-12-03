import { Extension } from '@tiptap/core'
import { ArticleHistoryPanel } from './article-history-panel.jsx'
"use client"

import { useEffect, useRef, useState, useMemo } from "react"
import { EditorContent, EditorContext, useEditor } from "@tiptap/react"

// --- Tiptap Core Extensions ---
import { StarterKit } from "@tiptap/starter-kit"
import { Image } from "@tiptap/extension-image"
import { TaskItem, TaskList } from "@tiptap/extension-list"
import { TextAlign } from "@tiptap/extension-text-align"
import { Typography } from "@tiptap/extension-typography"
import { Highlight } from "@tiptap/extension-highlight"
import { Subscript } from "@tiptap/extension-subscript"
import { Superscript } from "@tiptap/extension-superscript"
import { Selection } from "@tiptap/extensions"

// --- UI Primitives ---
import { Button } from "@/components/tiptap-ui-primitive/button"
import { Spacer } from "@/components/tiptap-ui-primitive/spacer"
import {
  Toolbar,
  ToolbarGroup,
  ToolbarSeparator,
} from "@/components/tiptap-ui-primitive/toolbar"

// --- Tiptap Node ---
import { ImageUploadNode } from "@/components/tiptap-node/image-upload-node/image-upload-node-extension"
import { HorizontalRule } from "@/components/tiptap-node/horizontal-rule-node/horizontal-rule-node-extension"
import "@/components/tiptap-node/blockquote-node/blockquote-node.scss"
import "@/components/tiptap-node/code-block-node/code-block-node.scss"
import "@/components/tiptap-node/horizontal-rule-node/horizontal-rule-node.scss"
import "@/components/tiptap-node/list-node/list-node.scss"
import "@/components/tiptap-node/image-node/image-node.scss"
import "@/components/tiptap-node/heading-node/heading-node.scss"
import "@/components/tiptap-node/paragraph-node/paragraph-node.scss"

// --- Tiptap UI ---
import { HeadingDropdownMenu } from "@/components/tiptap-ui/heading-dropdown-menu"
import { ImageUploadButton } from "@/components/tiptap-ui/image-upload-button"
import { ListDropdownMenu } from "@/components/tiptap-ui/list-dropdown-menu"
import { BlockquoteButton } from "@/components/tiptap-ui/blockquote-button"
import { CodeBlockButton } from "@/components/tiptap-ui/code-block-button"
import {
  ColorHighlightPopover,
  ColorHighlightPopoverContent,
  ColorHighlightPopoverButton,
} from "@/components/tiptap-ui/color-highlight-popover"
import {
  LinkPopover,
  LinkContent,
  LinkButton,
} from "@/components/tiptap-ui/link-popover"
import { MarkButton } from "@/components/tiptap-ui/mark-button"
import { TextAlignButton } from "@/components/tiptap-ui/text-align-button"
import { UndoRedoButton } from "@/components/tiptap-ui/undo-redo-button"

// --- Icons ---
import { ArrowLeftIcon } from "@/components/tiptap-icons/arrow-left-icon"
import { HighlighterIcon } from "@/components/tiptap-icons/highlighter-icon"
import { LinkIcon } from "@/components/tiptap-icons/link-icon"

// --- Hooks ---
import { useIsBreakpoint } from "@/hooks/use-is-breakpoint"
import { useWindowSize } from "@/hooks/use-window-size"
import { useCursorVisibility } from "@/hooks/use-cursor-visibility"

// --- Components ---
import { ThemeToggle } from "@/components/tiptap-templates/simple/theme-toggle"

// --- Lib ---
import { handleImageUpload, MAX_FILE_SIZE } from "@/lib/tiptap-utils"

// --- Styles ---
import "@/components/tiptap-templates/simple/simple-editor.scss"

// import content from "@/components/tiptap-templates/simple/data/content.json"

// --- collaboration ---
import { Collaboration } from '@tiptap/extension-collaboration'
import { CollaborationCaret } from '@tiptap/extension-collaboration-caret'
import { HocuspocusProvider } from '@hocuspocus/provider'
import * as Y from 'yjs'


const MainToolbarContent = ({
  onHighlighterClick,
  onLinkClick,
  isMobile,
}: {
  onHighlighterClick: () => void
  onLinkClick: () => void
  isMobile: boolean
}) => {
  return (
    <>
      <Spacer />

      <ToolbarGroup>
        <UndoRedoButton action="undo" />
        <UndoRedoButton action="redo" />
      </ToolbarGroup>

      <ToolbarSeparator />

      <ToolbarGroup>
        <HeadingDropdownMenu modal={false} levels={[1, 2, 3, 4]} />
        <ListDropdownMenu
          modal={false}
          types={["bulletList", "orderedList", "taskList"]}
        />
        <BlockquoteButton />
        <CodeBlockButton />
      </ToolbarGroup>

      <ToolbarSeparator />

      <ToolbarGroup>
        <MarkButton type="bold" />
        <MarkButton type="italic" />
        <MarkButton type="strike" />
        <MarkButton type="code" />
        <MarkButton type="underline" />
        {!isMobile ? (
          <ColorHighlightPopover />
        ) : (
          <ColorHighlightPopoverButton onClick={onHighlighterClick} />
        )}
        {!isMobile ? <LinkPopover /> : <LinkButton onClick={onLinkClick} />}
      </ToolbarGroup>

      <ToolbarSeparator />

      <ToolbarGroup>
        <MarkButton type="superscript" />
        <MarkButton type="subscript" />
      </ToolbarGroup>

      <ToolbarSeparator />

      <ToolbarGroup>
        <TextAlignButton align="left" />
        <TextAlignButton align="center" />
        <TextAlignButton align="right" />
        <TextAlignButton align="justify" />
      </ToolbarGroup>

      <ToolbarSeparator />

      <ToolbarGroup>
        <ImageUploadButton text="Add" />
      </ToolbarGroup>

      <Spacer />

      {isMobile && <ToolbarSeparator />}

      <ToolbarGroup>
        <ThemeToggle />
      </ToolbarGroup>
    </>
  )
}

const MobileToolbarContent = ({
  type,
  onBack,
}: {
  type: "highlighter" | "link"
  onBack: () => void
}) => (
  <>
    <ToolbarGroup>
      <Button variant="ghost" onClick={onBack}>
        <ArrowLeftIcon className="tiptap-button-icon" />
        {type === "highlighter" ? (
          <HighlighterIcon className="tiptap-button-icon" />
        ) : (
          <LinkIcon className="tiptap-button-icon" />
        )}
      </Button>
    </ToolbarGroup>

    <ToolbarSeparator />

    {type === "highlighter" ? (
      <ColorHighlightPopoverContent />
    ) : (
      <LinkContent />
    )}
  </>
)

const ArticleBlockIds = Extension.create({
  name: 'articleBlockIds',
  addGlobalAttributes() {
    return [{
      types: ['paragraph', 'heading', 'blockquote', 'codeBlock', 'bulletList', 'orderedList', 'taskList', 'image', 'horizontalRule'],
      attributes: { blockId: { default: null } },
    }]
  },
})

function newId() {
  const bytes = globalThis.crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  const hex = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

export function SimpleEditor(props: SimpleEditorProps) {
  const [roomId, setRoomId] = useState(props.roomId)
  const [mainRoom, setMainRoom] = useState(props.roomId)
  const changeRoom = (id: string, main = false) => { if (main) setMainRoom(id); setRoomId(id) }
  return <RoomEditor key={roomId} {...props} roomId={roomId} changeRoom={changeRoom} hostRoom={roomId === mainRoom} isolatedEntry={!props.onSaveReady} />
}

type SaveDraft = (id: string, publish: boolean, done: (revisionId: string | null) => void) => void

interface SimpleEditorProps {
  onSaveReady?: (save: SaveDraft | null) => void
  title?: string
  onTitleChange?: (newTitle: string) => void
  initialContent?: any
  onUpdate?: (args: { editor: any }) => void
  collabUrl?: string
  roomId?: string
  token?: string
  userInfo?: { name: string; color: string }
}

function RoomEditor({
  changeRoom,
  hostRoom,
  isolatedEntry,
  onSaveReady,
  title, 
  onTitleChange, 
  initialContent, 
  onUpdate, 
  collabUrl, 
  roomId, 
  token, 
  userInfo
 }: SimpleEditorProps & { changeRoom: (id: string, main?: boolean) => void; hostRoom: boolean; isolatedEntry: boolean }) {
  const isMobile = useIsBreakpoint()
  const { height } = useWindowSize()
  const [mobileView, setMobileView] = useState<"main" | "highlighter" | "link">(
    "main"
  )
  const toolbarRef = useRef<HTMLDivElement>(null)

  const isCollabActive = !!(collabUrl && roomId)

  const [ydoc] = useState(() => new Y.Doc())
  const metadata = useMemo(() => ydoc.getMap<string>('article-metadata'), [ydoc])
  const [draftTitle, setDraftTitle] = useState('')
  useEffect(() => {
    const update = () => setDraftTitle(metadata.get('title') ?? '')
    metadata.observe(update)
    update()
    return () => metadata.unobserve(update)
  }, [metadata])

  // The collaborative document is rebuilt from the Y.Doc, which stays empty until the
  // server answers. Without this flag the editor would be editable while empty and the
  // first keystroke would push that empty document into the host app, wiping the article.
  const [collabSynced, setCollabSynced] = useState(!isCollabActive)
  const [readOnly, setReadOnly] = useState(!!roomId?.startsWith('review:'))
  const [versionSaver, setVersionSaver] = useState<SaveDraft | null>(null)
  const [collabError, setCollabError] = useState<string | null>(null)

  // 在首次渲染时同步构建 Provider，确保 extensions 装载时拿到非空的对象
  const provider = useMemo(() => {
    if (!isCollabActive) return null
    return new HocuspocusProvider({
      url: collabUrl,
      name: roomId,
      document: ydoc,
      token: token || '',
      onAuthenticated: ({ scope }) => setReadOnly(scope === 'readonly'),
      onSynced: ({ state }) => { setCollabSynced(state); if (state) setCollabError(null) },
      onDisconnect: () => setCollabSynced(false),
      onClose: () => setCollabSynced(false),
      onAuthenticationFailed: ({ reason }) => {
        setCollabError(reason)
        setCollabSynced(false)
      },
    })
  }, [isCollabActive, collabUrl, roomId, token, ydoc])

  // 销毁组件时释放提供者资源
  useEffect(() => {
    return () => {
      provider?.destroy()
    }
  }, [provider])


  const editor = useEditor({
    immediatelyRender: false,
    editable: !readOnly && (!isCollabActive || collabSynced),
    editorProps: {
      attributes: {
        autocomplete: "off",
        autocorrect: "off",
        autocapitalize: "off",
        "aria-label": "Main content area, start typing to enter text.",
        class: "simple-editor",
      },
    },
    extensions: [
      ArticleBlockIds,
      StarterKit.configure({
        horizontalRule: false,
        link: {
          openOnClick: false,
          enableClickSelection: true,
        },
        undoRedo: !isCollabActive ? {} : false, 
      }),
      HorizontalRule,
      TextAlign.configure({ types: ["heading", "paragraph"] }),
      TaskList,
      TaskItem.configure({ nested: true }),
      Highlight.configure({ multicolor: true }),
      Image,
      Typography,
      Superscript,
      Subscript,
      Selection,
      ImageUploadNode.configure({
        accept: "image/*",
        maxSize: MAX_FILE_SIZE,
        limit: 3,
        upload: handleImageUpload,
        onError: (error) => console.error("Upload failed:", error),
      }),
      ...(provider ? [
        Collaboration.configure({
          document: ydoc,
        }),
        CollaborationCaret.configure({
          provider: provider,
          user: {
            name: userInfo?.name || 'Anonymous',
            color: userInfo?.color || '#ffcc00', // 协同光标气泡框颜色 
          }
        })
      ] : [])
    ],
    content: !isCollabActive ? (initialContent !== undefined ? initialContent : { type: "doc", content: [] }) : undefined,
    onUpdate: (args) => {
      // Never report an unsynced collaborative document: the host app would store the
      // empty document as the new article body on the next save.
      if (isCollabActive && !collabSynced) return
      if (onUpdate) {
        onUpdate(args)
      }
    }
  })

  useEffect(() => {
    if (!editor || editor.isDestroyed) return
    editor.setEditable(!readOnly && (!isCollabActive || collabSynced))
  }, [editor, isCollabActive, collabSynced, readOnly])

  useEffect(() => {
    if (!isCollabActive && editor && initialContent && !editor.isDestroyed) {
      const currentJson = editor.getJSON()
      if (JSON.stringify(currentJson) !== JSON.stringify(initialContent)) {
        editor.commands.setContent(initialContent, { emitUpdate: false })
      }
    }
  }, [editor, initialContent, isCollabActive])

  const rect = useCursorVisibility({
    editor,
    overlayHeight: toolbarRef.current?.getBoundingClientRect().height ?? 0,
  })

  useEffect(() => {
    if (!isMobile && mobileView !== "main") {
      setMobileView("main")
    }
  }, [isMobile, mobileView])

  function assignBlockIds() {
    if (!editor) return
    const transaction = editor.state.tr
    const seen = new Set<string>()
    editor.state.doc.forEach((node, offset) => {
      if (!Object.hasOwn(node.attrs, 'blockId')) return
      const id = node.attrs.blockId
      if (!id || seen.has(id)) transaction.setNodeMarkup(offset, undefined, { ...node.attrs, blockId: newId() })
      else seen.add(id)
    })
    if (transaction.docChanged) editor.view.dispatch(transaction)
  }

  useEffect(() => {
    if (!provider || !collabSynced || readOnly) return
    const prefix = 'article-checkpoint:'
    let pending: { id: string; done: (value: string | null) => void; timer: ReturnType<typeof setTimeout> } | null = null
    const finish = (value: string | null) => {
      const request = pending
      if (!request) return
      clearTimeout(request.timer)
      pending = null
      request.done(value)
    }
    const reply = ({ payload }: { payload: string }) => {
      if (!payload.startsWith(prefix) || !pending) return
      try {
        const result = JSON.parse(payload.slice(prefix.length))
        if (result.requestId === pending.id) finish(result.error ? null : result.revisionId ?? '')
      } catch {
        finish(null)
      }
    }
    provider.on('stateless', reply)
    const save: SaveDraft = (id, publish, done) => {
      if (pending || !provider.synced) { done(null); return }
      pending = { id, done, timer: setTimeout(() => finish(null), 10000) }
      try {
        assignBlockIds()
        provider.flushPendingUpdates()
        provider.sendStateless(prefix + (publish ? '' : 'draft:') + id)
      } catch {
        finish(null)
      }
    }
    setVersionSaver(() => save)
    if (hostRoom && !isolatedEntry) onSaveReady?.(save)
    return () => {
      provider.off('stateless', reply)
      onSaveReady?.(null)
      setVersionSaver(null)
      finish(null)
    }
  }, [provider, collabSynced, onSaveReady, readOnly, hostRoom, isolatedEntry, editor])

  return (
    <div className="simple-editor-wrapper">
      <EditorContext.Provider value={{ editor }}>
        <Toolbar
          ref={toolbarRef}
          className="tiptap-sticky-toolbar"
          style={{
              /*
            ...(isMobile
              ? {
                  bottom: `calc(100% - ${height - rect.y}px)`,
                }
              : {}),
              */
          }}
        >
          {mobileView === "main" ? (
            <MainToolbarContent
              onHighlighterClick={() => setMobileView("highlighter")}
              onLinkClick={() => setMobileView("link")}
              isMobile={isMobile}
            />
          ) : (
            <MobileToolbarContent
              type={mobileView === "highlighter" ? "highlighter" : "link"}
              onBack={() => setMobileView("main")}
            />
          )}
        </Toolbar>

        {provider && <ArticleHistoryPanel provider={provider} roomId={roomId} changeRoom={changeRoom} editor={editor}
          title={draftTitle} collabSynced={collabSynced} saveVersion={collabSynced && versionSaver ? (commit: boolean, done: (value: string | null) => void) => versionSaver(newId(), commit, done) : null} />}

        {/* 文章标题 */}
        <div className="simple-editor-content">
          {isCollabActive && !collabSynced ? (
            <div className="simple-editor-collab-status" role="status">
              {collabError
                ? `Collaborative editing is unavailable: ${collabError}. The document is read-only until the connection is restored.`
                : "Connecting to the collaborative document..."}
            </div>
          ) : null}
          <input
            type="text"
            className="simple-editor-title-input"
            placeholder="Article title..."
            disabled={readOnly || (isCollabActive && !collabSynced)}
            maxLength={512}
            value={isCollabActive ? draftTitle : title || ""}
            onChange={(e) => {
              if (isCollabActive) {
                metadata.set('title', e.target.value)
              } else if (onTitleChange) {
                onTitleChange(e.target.value)
              }
            }}
          />

          <EditorContent
            editor={editor}
            role="presentation"
            className="simple-editor-editor"
          />
        </div>
      </EditorContext.Provider>
    </div>
  )
}

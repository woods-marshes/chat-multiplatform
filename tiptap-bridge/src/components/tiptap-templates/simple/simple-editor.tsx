import { createPortal } from 'react-dom'
import { articleText } from '../../../article-strings.js';
import { Extension } from '@tiptap/core'
import { ArticleHistoryPanel } from './article-history-panel.jsx'
"use client"

import { useCallback, useEffect, useRef, useState, useMemo } from "react"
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

// --- Components ---
import { ThemeToggle } from "@/components/tiptap-templates/simple/theme-toggle"

// --- Lib ---
import { articleImageErrorKey, uploadArticleImage } from "@/article-image.js"

// --- Styles ---
import "@/components/tiptap-templates/simple/simple-editor.scss"


// --- collaboration ---
import { Collaboration } from '@tiptap/extension-collaboration'
import { CollaborationCaret } from '@tiptap/extension-collaboration-caret'
import { HocuspocusProvider, HocuspocusProviderWebsocket } from '@hocuspocus/provider'
import { articleRecovery, recoveryKey } from '@/article-recovery.js'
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
        <ImageUploadButton text={articleText("Add")} />
      </ToolbarGroup>

      <Spacer />

      {isMobile && <ToolbarSeparator />}

      <ToolbarGroup>
        {!("kmpJsBridge" in window) && <ThemeToggle />}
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
  const changeRoom = (id: string, main = false) => {
    if (main) {
      setMainRoom(id)
      props.onMainRoomChanged?.(id)
    }
    setRoomId(id)
  }
  return <RoomEditor key={roomId} {...props} roomId={roomId} changeRoom={changeRoom} hostRoom={roomId === mainRoom} isolatedEntry={!props.onSaveReady} />
}

type SaveDraft = (id: string, publish: boolean, done: (revisionId: string | null) => void) => void

interface SimpleEditorProps {
  onMainRoomChanged?: (room: string) => void
  onSaveReady?: (save: SaveDraft | null) => void
  title?: string
  onTitleChange?: (newTitle: string) => void
  initialContent?: any
  recoveryActor?: string
  recoveryInstance?: string
  recoveryHost?: (key: string, update?: Uint8Array) => Promise<Uint8Array | undefined>
  shellPhase?: (phase: string) => void
  nativeToolbar?: boolean
  offlineEntry?: boolean
  nativeCommands?: (run: ((action: string, payload?: any) => void) | null) => void
  collabUrl?: string
  roomId?: string
  token?: string
  imageUploadUrl?: string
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
  recoveryActor, recoveryInstance, recoveryHost, shellPhase, nativeCommands, nativeToolbar, offlineEntry,
  collabUrl, 
  roomId, 
  token, 
  imageUploadUrl,
  userInfo
 }: SimpleEditorProps & { changeRoom: (id: string, main?: boolean) => void; hostRoom: boolean; isolatedEntry: boolean }) {
  const isMobile = useIsBreakpoint()
  const [mobileView, setMobileView] = useState<"main" | "highlighter" | "link">(
    "main"
  )
  const latestToken = useRef(token)
  latestToken.current = token
  const latestImageUploadUrl = useRef(imageUploadUrl)
  latestImageUploadUrl.current = imageUploadUrl

  const titleInput = useRef<HTMLInputElement>(null)
  const root = useRef<HTMLDivElement>(null)
  const uploadInput = useRef<HTMLInputElement>(null)
  const isCollabActive = !!(collabUrl && roomId)

  const [ydoc] = useState(() => new Y.Doc())
  const metadata = useMemo(() => ydoc.getMap<string>('article-metadata'), [ydoc])
  const [composingTitle, setComposingTitle] = useState<string | null>(null)
  const [draftTitle, setDraftTitle] = useState('')
  useEffect(() => {
    const update = () => setDraftTitle(metadata.get('title') ?? '')
    metadata.observe(update)
    update()
    return () => metadata.unobserve(update)
  }, [metadata])

  const [collabSynced, setCollabSynced] = useState(!isCollabActive)
  const [initialSyncSlow, setInitialSyncSlow] = useState(false)
  useEffect(() => {
    if (!isCollabActive || collabSynced) { setInitialSyncSlow(false); return }
    const timer = setTimeout(() => setInitialSyncSlow(true), 8000)
    return () => clearTimeout(timer)
  }, [isCollabActive, collabSynced])
  const [knownState, setKnownState] = useState(false)
  const [hasRecovery, setHasRecovery] = useState(false)
  const [everWritable, setEverWritable] = useState(false)
  const [readOnly, setReadOnly] = useState(!!roomId?.startsWith('review:'))
  const [revoked, setRevoked] = useState(false)
  const [versionSaver, setVersionSaver] = useState<SaveDraft | null>(null)
  const [localState, setLocalState] = useState('')
  const [notice, setNotice] = useState('')
  // Cloud draft state: the server persists every sync frame, so the editor only has to report
  // what it knows. `checkpoint` covers the explicit/auto draft checkpoints, `savedAt` their receipt.
  const [checkpoint, setCheckpoint] = useState<'' | 'saving' | 'failed'>('')
  const [savedAt, setSavedAt] = useState(0)
  const [dirty, setDirty] = useState(false)
  const lastEdit = useRef(0)
  const savedEdit = useRef(0)
  const autosave = useRef<(() => void) | null>(null)
  const autosaveTimer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const markEdited = useCallback(() => {
    lastEdit.current++
    setDirty(true)
    setNotice('')
    clearTimeout(autosaveTimer.current)
    autosaveTimer.current = setTimeout(() => autosave.current?.(), 2000)
  }, [])
  const [provider, setProvider] = useState<HocuspocusProvider | null>(null)
  const writable = !revoked && !readOnly && (!isCollabActive || (knownState && (collabSynced || everWritable || (offlineEntry && hasRecovery))))
  const waitingForDocument = isCollabActive && !knownState && !collabSynced
  const [historySlot, setHistorySlot] = useState<HTMLDivElement | null>(null)
  const phase = useRef(shellPhase)
  phase.current = shellPhase
  const metrics = useRef({ bytes: 0, frames: 0, sentFrames: 0, connections: 0 })
  function measure(name: string) {
    performance.mark(`article-editor:${name}`, { detail: { ...metrics.current } })
    phase.current?.(name)
  }

  useEffect(() => {
    if (!isCollabActive || !collabUrl || !roomId) return
    let disposed = false
    let connection: HocuspocusProvider | null = null
    let transport: HocuspocusProviderWebsocket | null = null
    const key = recoveryKey(recoveryInstance, recoveryActor, roomId)
    const recovery = articleRecovery(key, ydoc, recoveryHost)
    let retry: ReturnType<typeof setTimeout> | undefined
    const unavailable = () => {
      if (disposed || retry !== undefined) return
      setCollabSynced(false)
      transport?.disconnect()
      retry = setTimeout(() => { retry = undefined; if (!disposed) void transport?.connect() }, 3000)
    }
    const denied = () => {
      if (disposed) return
      clearTimeout(retry)
      setRevoked(true)
      setReadOnly(true)
      setCollabSynced(false)
      transport?.disconnect()
      measure('access-revoked')
    }
    void (async () => {
      try {
        const restored = await recovery.restore()
        if (disposed) return
        if (restored) {
          setKnownState(true)
          setHasRecovery(true)
          setLocalState('local')
          measure('local-restored')
        }
      } catch {
        if (disposed) return
        setLocalState('storage-error')
      }
      if (disposed) return
      transport = new HocuspocusProviderWebsocket({ url: collabUrl, autoConnect: false })
      connection = new HocuspocusProvider({
        websocketProvider: transport, name: roomId, document: ydoc, token: () => latestToken.current ?? '',
        flushDelay: 40,
        onOpen: () => { metrics.current.connections++; measure('socket-open') },
        onAuthenticated: ({ scope }) => {
          setReadOnly(scope === 'readonly')
          if (scope !== 'readonly') setEverWritable(true)
          measure('authenticated')
        },
        onSynced: ({ state }) => {
          setCollabSynced(state)
          if (state) { setKnownState(true); measure('synchronized') }
        },
        onDisconnect: () => setCollabSynced(false),
        onClose: ({ event }) => {
          setCollabSynced(false)
          if (event.code === 4403 || event.reason === 'article-access-revoked') denied()
          else if (event.reason === 'article-auth-unavailable') unavailable()
        },
        onAuthenticationFailed: ({ reason }) => reason === 'article-auth-unavailable' ? unavailable() : denied(),
        onOutgoingMessage: () => { metrics.current.sentFrames++ },
        onMessage: ({ event }) => { metrics.current.frames++; metrics.current.bytes += event.data?.byteLength ?? 0 },
      })
      // The transient 'storing' state is no longer surfaced, so skip it to avoid a re-render per keystroke.
      recovery.start((value: string) => { if (value === 'storing') return; setLocalState(value); if (value === "local") setHasRecovery(true) })
      setProvider(connection)
      connection.attach()
      void transport.connect()
    })()
    return () => {
      disposed = true
      clearTimeout(retry)
      recovery.close()
      // Leaving the editor should not discard the latest editable state from the article
      // projection. Flush a draft checkpoint before the provider is torn down; the normal idle
      // checkpoint may not have run yet when the user immediately navigates away.
      if (connection?.synced && !readOnly && !roomId?.startsWith('review:') && lastEdit.current !== savedEdit.current) {
        try {
          assignBlockIds()
          connection.flushPendingUpdates()
          connection.sendStateless('article-checkpoint:draft:' + newId())
        } catch {
          // Best effort: the room state is still persisted by the normal sync path.
        }
      }
      connection?.destroy()
      transport?.destroy()
      measure('closed')
    }
  }, [isCollabActive, collabUrl, roomId, ydoc, recoveryActor, recoveryInstance, recoveryHost])

  useEffect(() => {
    if (provider?.isAuthenticated && token) void provider.sendToken()
  }, [provider, token])

  const editor = useEditor({
    immediatelyRender: false,
    editable: writable,
    shouldRerenderOnTransaction: false,
    editorProps: {
      attributes: {
        autocomplete: "off",
        autocorrect: "off",
        autocapitalize: "off",
        "aria-label": articleText("Main content area, start typing to enter text."),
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
        maxSize: 0,
        limit: 3,
        upload: (file, onProgress, abortSignal) =>
          uploadArticleImage(file, {
            uploadUrl: latestImageUploadUrl.current,
            token: latestToken.current,
            onProgress,
            signal: abortSignal,
          }),
        onSuccess: () => setNotice(''),
        onError: (error) => setNotice(articleText(articleImageErrorKey(error))),
      }),
      ...(provider ? [
        Collaboration.configure({
          document: ydoc,
        }),
        CollaborationCaret.configure({
          provider: provider,
          user: {
            name: userInfo?.name || articleText("Anonymous"),
            color: userInfo?.color || '#ffcc00', // 协同光标气泡框颜色 
          }
        })
      ] : [])
    ],
    content: !isCollabActive ? (initialContent !== undefined ? initialContent : { type: "doc", content: [] }) : undefined,
    onUpdate: ({ editor: updatedEditor, transaction }) => {
      if (transaction.docChanged && updatedEditor.isEditable) markEdited()
    },
  }, [provider])

  useEffect(() => {
    if (!editor || editor.isDestroyed) return
    if (editor.isEditable !== writable) editor.setEditable(writable, false)
    if (writable) measure("input-ready")
  }, [editor, writable])

  useEffect(() => {
    if (!isCollabActive && editor && initialContent && !editor.isDestroyed) {
      const currentJson = editor.getJSON()
      if (JSON.stringify(currentJson) !== JSON.stringify(initialContent)) {
        editor.commands.setContent(initialContent, { emitUpdate: false })
      }
    }
  }, [editor, initialContent, isCollabActive])

  useEffect(() => {
    if (!isMobile && mobileView !== "main") {
      setMobileView("main")
    }
  }, [isMobile, mobileView])

  const insertImageFile = useCallback((file: File) => {
    if (!editor?.isEditable) return
    const anchor = editor.state.selection.getBookmark()
    const before = editor.state.doc
    setNotice('')
    void uploadArticleImage(file, { uploadUrl: imageUploadUrl, token }).then(src => {
      if (editor.isDestroyed || !editor.isEditable || editor.state.doc !== before) return
      const { from, to } = anchor.resolve(editor.state.doc)
      editor.chain().focus().setTextSelection({ from, to }).setImage({ src, alt: file.name }).run()
      setNotice('')
    }).catch(error => {
      const key = articleImageErrorKey(error)
      if (key) setNotice(articleText(key))
    })
  }, [editor, imageUploadUrl, token])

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
    if (!provider || !editor || !collabSynced || readOnly) return
    const prefix = 'article-checkpoint:'
    type Request = { id: string; publish: boolean; auto: boolean; done: (value: string | null) => void; timer: ReturnType<typeof setTimeout> | null; edit: number }
    let active: Request | null = null
    const queue: Request[] = []
    const settle = (request: Request, value: string | null) => {
      if (request.timer) clearTimeout(request.timer)
      if (active === request) active = null
      if (value === null) {
        setCheckpoint('failed')
      } else {
        savedEdit.current = request.edit
        setSavedAt(Date.now())
        setDirty(lastEdit.current !== request.edit)
        setCheckpoint('')
        measure("checkpoint-ack")
      }
      request.done(value)
      pump()
    }
    const reply = ({ payload }: { payload: string }) => {
      if (!payload.startsWith(prefix) || !active) return
      try {
        const result = JSON.parse(payload.slice(prefix.length))
        if (result.requestId === active.id) settle(active, result.error ? null : result.revisionId ?? '')
      } catch {
        if (active) settle(active, null)
      }
    }
    // Requests run one at a time so an automatic draft checkpoint never makes an explicit
    // save or publish fail just because it happened to be in flight.
    const pump = () => {
      if (active || !queue.length) return
      const request = queue.shift() as Request
      if (!provider.synced || editor?.view.composing || titleInput.current?.dataset.composing === "true") {
        request.done(null)
        pump()
        return
      }
      active = request
      setCheckpoint('saving')
      measure("checkpoint-sent")
      request.timer = setTimeout(() => settle(request, null), 10000)
      try {
        assignBlockIds()
        request.edit = lastEdit.current
        provider.flushPendingUpdates()
        provider.sendStateless(prefix + (request.publish ? '' : 'draft:') + request.id)
      } catch {
        settle(request, null)
      }
    }
    const enqueue = (id: string, publish: boolean, auto: boolean, done: (value: string | null) => void) => {
      queue.push({ id, publish, auto, done, timer: null, edit: lastEdit.current })
      pump()
    }
    provider.on('stateless', reply)
    const save: SaveDraft = (id, publish, done) => enqueue(id, publish, false, done)
    // Idle autosave: a draft checkpoint persists the room and refreshes the author projection,
    // so the REST side (my articles, space chapter choices) stops lagging behind the editor.
    autosave.current = () => {
      if (active || queue.length || !provider.synced) return
      if (lastEdit.current === savedEdit.current) return
      enqueue(newId(), false, true, () => {})
    }
    setVersionSaver(() => save)
    if (hostRoom && !isolatedEntry) onSaveReady?.(save)
    return () => {
      provider.off('stateless', reply)
      onSaveReady?.(null)
      setVersionSaver(null)
      autosave.current = null
      if (active) settle(active, null)
      queue.splice(0).forEach(request => request.done(null))
    }
  }, [provider, collabSynced, onSaveReady, readOnly, hostRoom, isolatedEntry, editor])

  useEffect(() => {
    if (!editor) return
    const element = editor.view.dom
    const viewport = window.visualViewport
    const reveal = () => {
      if (!editor.view.hasFocus() || editor.view.composing) return
      editor.commands.scrollIntoView()
    }
    viewport?.addEventListener('resize', reveal)
    let frame = 0
    let samples = 0
    const sample = (event: InputEvent) => {
      if (frame || samples >= 100 || event.isComposing) return
      const started = performance.now()
      frame = requestAnimationFrame(() => {
        performance.measure('article-editor:input-to-frame', { start: started, end: performance.now() })
        samples++
        frame = 0
      })
    }
    element.addEventListener('beforeinput', sample)
    return () => {
      if (frame) cancelAnimationFrame(frame)
      viewport?.removeEventListener('resize', reveal)
      element.removeEventListener('beforeinput', sample)
    }
  }, [editor])

  useEffect(() => {
    if (!editor || !nativeCommands) return
    nativeCommands((action, payload) => {
      if (action === 'history') { root.current?.querySelector<HTMLButtonElement>('.article-history-entry')?.click(); return }
      if (action === 'title') { titleInput.current?.focus(); return }
      if (action === 'image-error') {
        if (payload && typeof payload.key === 'string' && payload.key) setNotice(articleText(payload.key))
        return
      }
      if (action === 'insert-image') {
        const src = payload && typeof payload.url === 'string' ? payload.url : ''
        const alt = payload && typeof payload.name === 'string' && payload.name ? payload.name : 'image'
        if (!src || !editor.isEditable) {
          setNotice(articleText('Could not process this image.'))
          return
        }
        editor.chain().focus().setImage({ src, alt }).run()
        setNotice('')
        return
      }
      if (!editor.isEditable || editor.view.composing) return
      const chain = editor.chain().focus()
      if (action === 'bold') chain.toggleBold().run()
      else if (action === 'italic') chain.toggleItalic().run()
      else if (action === 'list') chain.toggleBulletList().run()
      else if (action === 'image') {
        uploadInput.current?.click()
      }
    })
    return () => nativeCommands(null)
  }, [editor, nativeCommands, insertImageFile])

  const status = revoked ? 'revoked'
    : readOnly ? 'readonly'
    : !isCollabActive ? 'local'
    : waitingForDocument ? 'connecting'
    : !collabSynced ? 'offline'
    : checkpoint === 'saving' ? 'saving'
    : checkpoint === 'failed' ? 'failed'
    : dirty ? 'pending'
    : savedAt ? 'saved' : 'connecting'
  const savedTime = savedAt
    ? new Date(savedAt).toLocaleTimeString(document.documentElement.lang || undefined, { hour: '2-digit', minute: '2-digit' })
    : ''
  const statusLabel = {
    connecting: articleText("Connecting to the cloud draft…"),
    saving: articleText("Saving the cloud draft…"),
    pending: articleText("New changes, saving shortly"),
    saved: articleText("Cloud draft saved") + (savedTime ? ' · ' + savedTime : ''),
    offline: articleText("Offline. Saved on this device only."),
    failed: articleText("Cloud draft not confirmed"),
    revoked: articleText("Access or draft generation changed. Local recovery is not sent to another room."),
    readonly: articleText("Read only"),
    local: articleText("Local editing"),
  }[status]
  const statusSub = status === 'offline' || status === 'failed'
    ? localState === 'local' ? articleText("Backed up on this device")
      : localState === 'storage-error' ? articleText("Local storage unavailable") : ''
    : ''
  const retryAutosave = () => { setCheckpoint(''); autosave.current?.() }

  return (
    <div ref={root} className="simple-editor-wrapper" data-native-toolbar={nativeToolbar || undefined}>
      <EditorContext.Provider value={{ editor }}>
        {!nativeToolbar && !readOnly && !waitingForDocument && <Toolbar className="tiptap-sticky-toolbar">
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
          <div ref={setHistorySlot} className="article-history-slot" />
        </Toolbar>}

        {provider && !waitingForDocument && createPortal(<ArticleHistoryPanel provider={provider} roomId={roomId} changeRoom={changeRoom} editor={editor}
          title={draftTitle} instance={recoveryInstance} hasRecovery={knownState} collabSynced={collabSynced} saveVersion={collabSynced && versionSaver ? (commit: boolean, done: (value: string | null) => void) => versionSaver(newId(), commit, done) : null} />, historySlot || root.current || document.body)}

        {/* 文章标题 */}
        <div className="simple-editor-content">
          {isCollabActive && !writable && !revoked ? (
            <div className="simple-editor-collab-status" role="status">
              {knownState ? articleText("Showing local recovery read-only until access is verified.")
                : initialSyncSlow ? articleText("The document has not synchronized. Retrying automatically; editing will unlock after synchronization.")
                : articleText("Connecting to the collaborative document. No trusted local copy is available.")}
            </div>
          ) : null}
          <div className="editor-status" role="status" data-state={status}>
            <span className="editor-status-dot" aria-hidden="true" />
            <span className="editor-status-text">{statusLabel}</span>
            {statusSub && <span className="editor-status-sub">{statusSub}</span>}
            {status === 'failed' && <button type="button" className="editor-status-retry" onClick={retryAutosave}>{articleText("Retry")}</button>}
          </div>
          {notice && <p className="editor-notice" role="alert">{notice}</p>}
          {!waitingForDocument && <>
          <input
            ref={titleInput}
            type="text"
            className="simple-editor-title-input"
            placeholder={articleText("Article title...")}
            disabled={!writable}
            maxLength={512}
            value={composingTitle ?? (isCollabActive ? draftTitle : title || "")}
            onCompositionStart={event => {
              event.currentTarget.dataset.composing = 'true'
              setComposingTitle(event.currentTarget.value)
            }}
            onCompositionEnd={event => {
              delete event.currentTarget.dataset.composing
              setComposingTitle(null)
              markEdited()
              if (isCollabActive) metadata.set('title', event.currentTarget.value)
              else onTitleChange?.(event.currentTarget.value)
            }}
            onChange={(e) => {
              if (e.currentTarget.dataset.composing === 'true') { setComposingTitle(e.target.value); return }
              if (isCollabActive) {
                markEdited()
                metadata.set('title', e.target.value)
              } else if (onTitleChange) {
                onTitleChange(e.target.value)
              }
            }}
          />

          {nativeToolbar && <input ref={uploadInput} type="file" accept="image/*" hidden onChange={event => {
            const file = event.target.files?.[0]
            event.target.value = ''
            if (file) insertImageFile(file)
          }} />}
          <EditorContent
            editor={editor}
            role="presentation"
            className="simple-editor-editor"
          />
          </>}
        </div>
      </EditorContext.Provider>
    </div>
  )
}

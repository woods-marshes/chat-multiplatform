export class ArticleImageError extends Error {
  constructor(key, status) {
    super(key)
    this.name = 'ArticleImageError'
    this.key = key
    this.status = status
  }
}

function abortError() {
  const error = new Error('Image upload cancelled')
  error.name = 'AbortError'
  return error
}

export function articleImageErrorKeyForResponse(status, payload) {
  const type = payload && typeof payload === 'object' && typeof payload.type === 'string' ? payload.type : ''
  if (status === 413 || type === 'FileTooLarge') return 'The image exceeds the server size limit.'
  if (status === 415 || type === 'UnsupportedFormat') return 'Unsupported image format.'
  if (status === 422 || type === 'ProcessingFailed' || type === 'NoFileProvided' || type === 'MultipleFiles') {
    return 'Could not process this image.'
  }
  if (status === 401 || status === 403) return 'Sign in to upload images.'
  if (status === 429) return 'Too many uploads. Try again later.'
  if (type === 'UploadFailed' || type === 'IoError' || type === 'Unknown' || status >= 500) {
    return 'Image upload failed. Check your connection and try again.'
  }
  return 'Image upload failed. Check your connection and try again.'
}

export function articleImageErrorKey(error) {
  if (error?.name === 'AbortError') return ''
  if (typeof error?.key === 'string' && error.key) return error.key
  if (typeof error?.status === 'number') return articleImageErrorKeyForResponse(error.status, null)
  return 'Image upload failed. Check your connection and try again.'
}

export function resolveUploadedImageUrl(url, uploadUrl) {
  if (typeof url !== 'string' || !url) return ''
  if (/^https?:\/\//i.test(url)) return url
  try {
    return new URL(url, uploadUrl).toString()
  } catch {
    return url
  }
}

/**
 * Uploads an article image to the Ktor server's image endpoint using the
 * configured bearer token. Progress is reported from the XHR upload stream.
 */
export function uploadArticleImage(
  file,
  { uploadUrl, token, onProgress, signal } = {},
) {
  if (!file) return Promise.reject(new ArticleImageError('Could not process this image.'))
  if (!uploadUrl) return Promise.reject(new ArticleImageError('Image upload is not available.'))
  if (!token) return Promise.reject(new ArticleImageError('Sign in to upload images.'))
  if (signal?.aborted) return Promise.reject(abortError())

  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    let settled = false
    const cleanup = () => {
      signal?.removeEventListener('abort', onSignalAbort)
    }
    const fail = error => {
      if (settled) return
      settled = true
      cleanup()
      reject(error)
    }
    const succeed = url => {
      if (settled) return
      settled = true
      cleanup()
      resolve(url)
    }
    const onSignalAbort = () => xhr.abort()

    xhr.open('POST', uploadUrl)
    xhr.setRequestHeader('Authorization', `Bearer ${token}`)
    xhr.setRequestHeader('Accept', 'application/json')
    signal?.addEventListener('abort', onSignalAbort)
    xhr.upload.onprogress = event => {
      if (event.lengthComputable && event.total > 0) {
        onProgress?.({ progress: Math.min(100, Math.round((event.loaded / event.total) * 100)) })
      }
    }
    xhr.onerror = () => fail(new ArticleImageError('Image upload failed. Check your connection and try again.'))
    xhr.onabort = () => fail(abortError())
    xhr.onload = () => {
      let payload = null
      try {
        payload = xhr.responseText ? JSON.parse(xhr.responseText) : null
      } catch {
        payload = null
      }
      if (xhr.status >= 200 && xhr.status < 300 && payload && typeof payload.url === 'string' && payload.url) {
        onProgress?.({ progress: 100 })
        succeed(resolveUploadedImageUrl(payload.url, uploadUrl))
        return
      }
      const key = articleImageErrorKeyForResponse(xhr.status, payload)
      fail(new ArticleImageError(key, xhr.status))
    }

    const form = new FormData()
    form.append('file', file, file.name || 'image')
    onProgress?.({ progress: 0 })
    xhr.send(form)
  })
}

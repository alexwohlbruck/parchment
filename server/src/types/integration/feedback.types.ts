/** A board feedback can be filed against (bugs, feature requests, …). */
export interface FeedbackBoard {
  id: string
  name: string
  slug: string
  description: string | null
}

/** The person a post is filed on behalf of, mirrored into the provider. */
export interface FeedbackAuthor {
  email: string
  name?: string
}

export interface FeedbackIdentity extends FeedbackAuthor {
  id: string
}

export interface FeedbackBoardsResponse {
  boards: FeedbackBoard[]
  portalLoginEnabled: boolean
}

export interface FeedbackPortalLogin {
  url: string
}

export interface FeedbackSubmission {
  boardId: string
  title: string
  content: string
  author: FeedbackAuthor
}

export interface SubmittedFeedback {
  id: string
  /** Link to the post on the provider's portal, when one can be built. */
  url: string | null
}

/** Collect user feedback — boards, and filing a post against one. */
export interface FeedbackCapability {
  listBoards(): Promise<FeedbackBoard[]>
  submitFeedback(input: FeedbackSubmission): Promise<SubmittedFeedback>
  isPortalLoginEnabled?(): boolean
  createPortalLogin?(
    identity: FeedbackIdentity,
    postUrl?: string,
  ): Promise<FeedbackPortalLogin>
}

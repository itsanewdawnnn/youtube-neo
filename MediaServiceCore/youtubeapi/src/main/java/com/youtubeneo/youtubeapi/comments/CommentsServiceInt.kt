package com.youtubeneo.youtubeapi.comments

import com.youtubeneo.mediaserviceinterfaces.data.CommentGroup
import com.youtubeneo.youtubeapi.comments.gen.getDislikeParams
import com.youtubeneo.youtubeapi.comments.gen.getLikeParams
import com.youtubeneo.youtubeapi.comments.gen.getActiveCommentItem
import com.youtubeneo.youtubeapi.comments.gen.getUnLikeParams
import com.youtubeneo.youtubeapi.comments.impl.CommentGroupImpl
import com.youtubeneo.googlecommon.common.helpers.RetrofitHelper

internal object CommentsServiceInt {
    private val mApi = RetrofitHelper.create(CommentsApi::class.java)

    fun getComments(key: String): CommentGroup? {
        val commentsResult = getCommentsResult(key)
        return commentsResult?.let { CommentGroupImpl(it) }
    }

    fun toggleLike(key: String) {
        val commentsResult = getCommentsResult(key)
        val activeCommentItem = commentsResult?.getActiveCommentItem()
        val likeParam = activeCommentItem?.let { if (it.isLiked == true) it.getUnLikeParams() else it.getLikeParams() }
        likeParam?.let { getActionResult(it) }
    }

    fun toggleDislike(key: String) {
        val commentsResult = getCommentsResult(key)
        val likeParam = commentsResult?.getActiveCommentItem()?.getDislikeParams()
        likeParam?.let { getActionResult(it) }
    }

    private fun getCommentsResult(commentsKey: String) = RetrofitHelper.get(mApi.getComments(CommentsApiParams.getCommentsQuery(commentsKey)))

    private fun getActionResult(actionKey: String) = RetrofitHelper.get(mApi.commentAction(CommentsApiParams.getActionQuery(actionKey)))
}
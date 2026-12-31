/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers

import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.EmojiPacksAlert
import org.telegram.ui.Components.StickersAlert
import org.telegram.ui.PhotoViewer.PhotoViewerActionBarContainer
import com.th3nekit.finegram.core.helpers.FGResourcesHelper

class PhotoViewerHelper(
    private val avatarsArr: ArrayList<TLRPC.Photo>,
    private var switchingToIndex: Int,
    private var avatarsDialogId: Long,
    private var parentFragment: BaseFragment,
    private var actionBarContainer: PhotoViewerActionBarContainer
) {

    fun getUserFull(): TLGen_UserFull? {
        return parentFragment.messagesController.getUserFull(avatarsDialogId)
    }

    fun getUserAvatarDate(): String {
        val avatar = avatarsArr.getOrNull(switchingToIndex)
        val userFull = getUserFull()

        return when {
            avatar?.date?.takeIf { it != 0 } != null -> formatDate(avatar.date, null)
            userFull?.fallback_photo?.date?.takeIf { it != 0 } != null -> formatDate(userFull.fallback_photo.date, getString(R.string.FallbackTooltip))
            userFull?.personal_photo?.date?.takeIf { it != 0 } != null -> formatDate(userFull.personal_photo.date, getString(R.string.CustomAvatarTooltip))
            else -> ""
        }
    }

    private fun formatDate(date: Int, subtitle: String?): String {
        if (date == 0) return ""

        val formattedDate = FGResourcesHelper.createDateAndTime(date.toLong())
        return subtitle?.let { "$formattedDate | $subtitle" } ?: formattedDate
    }

    fun getEmojiMarkup(): TLRPC.VideoSize? {
        val avatar = avatarsArr.getOrNull(switchingToIndex)
        if (avatar != null && avatar !is TLRPC.TL_photoEmpty) return FileLoader.getEmojiMarkup(avatar.video_sizes)

        val userFull = getUserFull()

        val hasVideoAvatar = when {
            avatar?.video_sizes?.isNotEmpty() == true -> true
            userFull?.profile_photo?.video_sizes?.isNotEmpty() == true -> true
            else -> false
        }

        val hasPublicVideoAvatar = userFull?.fallback_photo?.video_sizes?.isNotEmpty() == true

        return when {
            hasVideoAvatar -> FileLoader.getEmojiMarkup(avatar?.video_sizes ?: userFull?.profile_photo?.video_sizes)
            hasPublicVideoAvatar -> FileLoader.getEmojiMarkup(userFull.fallback_photo?.video_sizes)
            else -> null
        }
    }

    fun fetchSetId(animated: Boolean) {
        val subtitle = StringBuilder(getUserAvatarDate())

        val emojiMarkup = getEmojiMarkup() ?: return

        when (emojiMarkup) {
            is TLRPC.TL_videoSizeEmojiMarkup -> {
                val documentId = emojiMarkup.emoji_id
                AnimatedEmojiDrawable.getDocumentFetcher(parentFragment.currentAccount)
                    .fetchDocument(documentId) { document ->
                        AndroidUtilities.runOnUIThread {
                            if (actionBarContainer.subtitleTextView?.tag !== this) return@runOnUIThread
                            actionBarContainer.subtitleTextView?.setOnClickListener {
                                val inputSets = arrayListOf(MessageObject.getInputStickerSet(document))
                                EmojiPacksAlert(
                                    parentFragment,
                                    parentFragment.context,
                                    parentFragment.resourceProvider,
                                    inputSets
                                ).show()
                            }
                        }
                    }
                subtitle.append(" | ").append(getString(R.string.FG_OpenEmojiPack))
            }

            is TLRPC.TL_videoSizeStickerMarkup -> {
                val inputStickerSet = TLGen_InputStickerSet_inputStickerSetID().apply {
                    access_hash = emojiMarkup.stickerset.access_hash
                    id = emojiMarkup.stickerset.id
                }
                actionBarContainer.subtitleTextView?.setOnClickListener {
                    StickersAlert(
                        parentFragment.context,
                        parentFragment,
                        inputStickerSet,
                        null,
                        null,
                        parentFragment.resourceProvider,
                        true
                    ).show()
                }
                subtitle.append(" | ").append(getString(R.string.FG_OpenStickerPack))
            }
        }

        actionBarContainer.setSubtitle(subtitle.toString(), animated)
    }

    fun getSubtitle(): CharSequence {
        actionBarContainer.subtitleTextView?.let {
            it.tag = this
            it.setOnClickListener(null)
            it.isClickable = false
        }

        val avatar = avatarsArr.getOrNull(switchingToIndex)
        val chat = parentFragment.messagesController.getChat(-avatarsDialogId)

        return if (avatarsDialogId > 0) {
            getUserAvatarDate()
        } else if (chat != null) {
            val chatFull = parentFragment.messagesController.getChatFull(-avatarsDialogId)
            when {
                avatar?.date?.takeIf { it != 0 } != null -> FGResourcesHelper.createDateAndTime(avatar.date.toLong())
                chatFull?.chat_photo?.date?.takeIf { it != 0 } != null -> FGResourcesHelper.createDateAndTime(chatFull.chat_photo.date.toLong())
                else -> ""
            }
        } else {
            ""
        }
    }

    fun release() {
        avatarsArr.clear()
        switchingToIndex = 0
        avatarsDialogId = 0
    }

}

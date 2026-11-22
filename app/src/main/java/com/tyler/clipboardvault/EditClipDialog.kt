package com.tyler.clipboardvault

import android.app.Dialog
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.tyler.clipboardvault.databinding.DialogEditClipBinding

class EditClipDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val id = requireArguments().getLong(CLIP_ID)
        val binding = DialogEditClipBinding.inflate(layoutInflater)
        val item = ClipStore.find(id)
        binding.editor.setText(item?.text)
        binding.editor.setSelection(binding.editor.length())
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.edit_clip)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.save, null)
            .setPositiveButton(R.string.save_and_copy, null)
            .create()
        fun submit(copy: Boolean) {
            val text = binding.editor.text.toString()
            when (ClipStore.editText(id, text)) {
                ClipStore.EditResult.SAVED -> {
                    if (copy && item != null && !ClipboardCopier.copy(requireContext(), item.copy(text = text))) return
                    dismiss()
                    if (copy && activity is QuickPasteActivity) requireActivity().finish()
                }
                ClipStore.EditResult.BLANK -> binding.editor.error = getString(R.string.clip_blank)
                ClipStore.EditResult.DUPLICATE -> binding.editor.error = getString(R.string.clip_duplicate)
                ClipStore.EditResult.WRITE_FAILED -> binding.editor.error = getString(R.string.clip_write_failed)
                ClipStore.EditResult.UNAVAILABLE -> {
                    Toast.makeText(requireContext(), R.string.clip_unavailable, Toast.LENGTH_SHORT).show()
                    dismiss()
                }
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { submit(false) }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { submit(true) }
        }
        return dialog
    }

    companion object {
        private const val CLIP_ID = "clip_id"
        fun show(activity: FragmentActivity, id: Long) {
            EditClipDialog().apply { arguments = Bundle().apply { putLong(CLIP_ID, id) } }
                .show(activity.supportFragmentManager, "edit_clip")
        }
    }
}

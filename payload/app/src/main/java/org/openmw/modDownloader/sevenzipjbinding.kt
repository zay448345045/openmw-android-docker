package org.openmw.modDownloader

import android.util.Log
import net.sf.sevenzipjbinding.ArchiveFormat
import net.sf.sevenzipjbinding.ExtractAskMode
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IArchiveExtractCallback
import net.sf.sevenzipjbinding.IArchiveOpenCallback
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile

class GetVersionInfo {
    fun getVersionInfo() {
        val version = SevenZip.getSevenZipVersion()
        Log.i(
            TAG,
            "7-zip version: " + version.major + "." + version.minor + "." + version.build + " (" + version.version + "), " + version.date + version.copyright
        )
        Log.i(TAG, "7-Zip-JBinding version: " + SevenZip.getSevenZipJBindingVersion())
        Log.i(TAG, "Native library initialized: " + SevenZip.isInitializedSuccessfully())
    }

    companion object {
        private const val TAG = "SevenZipVersion"
    }
}

class Extract {
    fun extract(file: File?) {
        try {
            val randomAccessFile = RandomAccessFile(file, "r")
            val inStream = RandomAccessFileInStream(randomAccessFile)
            val callback = ArchiveOpenCallback()
            val inArchive = SevenZip.openInArchive(ArchiveFormat.SEVEN_ZIP, inStream, callback)

            val extractCallback = ArchiveExtractCallback()
            inArchive.extract(null, false, extractCallback)

            inArchive.close()
            inStream.close()
        } catch (e: FileNotFoundException) {
            Log.e(TAG, e.message!!)
        } catch (e: SevenZipException) {
            Log.e(TAG, e.message!!)
        } catch (e: IOException) {
            Log.e(TAG, e.message!!)
        }
    }


    private inner class ArchiveOpenCallback : IArchiveOpenCallback {
        override fun setTotal(files: Long?, bytes: Long?) {
            Log.i(TAG, "Archive open, total work: " + files + " files, " + bytes + " bytes")
        }

        override fun setCompleted(files: Long?, bytes: Long?) {
            Log.i(TAG, "Archive open, completed: " + files + " files, " + bytes + " bytes")
        }
    }

    private inner class ArchiveExtractCallback : IArchiveExtractCallback {
        @Throws(SevenZipException::class)
        override fun getStream(index: Int, extractAskMode: ExtractAskMode?): ISequentialOutStream {
            Log.i(TAG, "Extract archive, get stream: " + index + " to: " + extractAskMode)
            val stream = SequentialOutStream()
            return stream
        }

        @Throws(SevenZipException::class)
        override fun prepareOperation(extractAskMode: ExtractAskMode?) {
            Log.i(TAG, "Extract archive, prepare to: " + extractAskMode)
        }

        @Throws(SevenZipException::class)
        override fun setOperationResult(extractOperationResult: ExtractOperationResult) {
            Log.i(TAG, "Extract archive, completed with: " + extractOperationResult)
            if (extractOperationResult != ExtractOperationResult.OK) {
                throw SevenZipException(extractOperationResult.toString())
            }
        }

        @Throws(SevenZipException::class)
        override fun setTotal(total: Long) {
            Log.i(TAG, "Extract archive, work planned: " + total)
        }

        @Throws(SevenZipException::class)
        override fun setCompleted(complete: Long) {
            Log.i(TAG, "Extract archive, work completed: " + complete)
        }
    }

    private inner class SequentialOutStream : ISequentialOutStream {
        @Throws(SevenZipException::class)
        override fun write(data: ByteArray): Int {
            if (data == null || data.size == 0) {
                throw SevenZipException("null data")
            }
            Log.i(TAG, "Data to write: " + data.size)
            return data.size
        }
    }

    companion object {
        private const val TAG = "Extract"
    }
}